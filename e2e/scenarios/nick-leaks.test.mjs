import { ANY, assert, sleep, stays, suite, t, until } from '../lib/harness.mjs'

// What somebody without universaladmin.nick.see gets to know about a player with a nick. A chat line without the real
// name is not enough: every packet is searched, hover texts, the commands behind clicks and the heads in menus included.
suite('nick leaks', { config: { 'chat.protection.enabled': false } }, ({ server, scenario }) => {
  /** Joins and hides behind `nick`; whoever joins afterwards never got the real name from the server. */
  async function nicked (real, nick) {
    const star = await server.join(real, { permissions: ['nick.use'] })
    await star.run(`/nick ${nick} own`, t('nick.set-own-skin', nick))
    return star
  }

  /** On the team with every permission but the one to see who is behind a nick. */
  async function unknowing (name) {
    const player = await server.join(name, { op: true })
    await server.permission(name, 'nick.see', false)
    return player
  }

  /** The first answer to `line`, as the server sent it. */
  async function answer (player, line) {
    const since = player.now()
    player.say(line)
    await until(() => player.now() > since, { message: `${player.name} to be answered "${line}"` })
    await server.tick() // The rest of a longer answer would be taken for the next one.
    return player.messages[since]
  }

  function assertUnknown (real, since) {
    for (const [player, packets] of since) {
      assert.deepEqual(player.packets.holding(real, packets), [], `${player.name} was told the real name`)
    }
  }

  /** A command can overtake the closing of a menu, which then closes the page that the command has just opened. */
  async function closeMenu (player) {
    await player.menu.close()
    await server.tick()
  }

  /** The packets of `players` from here on, for assertUnknown(). */
  const from = (...players) => players.map(player => [player, player.packets.now()])

  scenario('a whisper reaches the nick, and the real name is nobody\'s', async () => {
    const [REAL, NICK] = ['Juniper_V', 'Thistle']
    const star = await nicked(REAL, NICK)
    const ghost = await server.join('Ghosty', { permissions: ['moderation.vanish'] })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    const guest = await server.join('Guest')
    const knowing = await server.join('Knowing', { permissions: ['nick.see', 'bypass.vanish'] })
    const nobody = await answer(guest, '/msg Nobody_X hi')
    const everything = from(guest)

    async function whispers (nick, real) {
      const quiet = [star.now(), ghost.now()]
      for (const command of ['/msg', '/tell', '/w', '/minecraft:tell']) {
        for (const name of [real, real.toLowerCase(), `"${real}"`, 'Ghosty']) {
          assert.deepEqual(await answer(guest, `${command} ${name} hi`), nobody, `${command} ${name}`)
        }
      }
      await server.tick()
      assert.ok(!star.saw(/whispers/, quiet[0]) && !ghost.saw(/whispers/, quiet[1]), 'a message arrived all the same')
      for (const command of ['/msg', '/tell', '/w', '/minecraft:tell']) {
        const since = star.now()
        assert.match((await answer(guest, `${command} ${nick} hello ${command}`)).text, new RegExp(`${nick}.*hello ${command}`))
        await star.sees(`hello ${command}`, { since })
      }
      for (const [name, reached] of [[nick, star], [real, star], ['Ghosty', ghost]]) {
        const since = reached.now()
        knowing.say(`/msg ${name} known as ${name}`)
        await reached.sees(`known as ${name}`, { since })
      }
      const since = guest.now()
      star.say('/msg Guest hello from me')
      assert.match(await guest.sees('hello from me', { since }), new RegExp(nick))
      assert.match((await answer(star, `/msg ${real} note to self`)).text, /note to self/)
    }

    await whispers(NICK, REAL)
    await star.die()
    await whispers(NICK, REAL)

    const offered = await guest.bot.tabComplete('/msg ', true, false)
    assert.ok(offered.some(({ match }) => match === NICK), 'the nick is offered')
    assert.deepEqual(offered.filter(({ match }) => match === REAL || match === 'Ghosty'), [])
    assertUnknown(REAL, everything)
  })

  // What the audit log and whoever may see real names read is checked along with it: it has to stay the real one.
  scenario('the answers, announcements and menus of the staff call a player by the nick', async () => {
    const [REAL, NICK] = ['Rowan_V', 'Bramble']
    const star = await nicked(REAL, NICK)
    const mod = await unknowing('Mod')
    const aide = await unknowing('Aide')
    const guest = await server.join('Onlooker')
    const lead = await server.join('Lead', { op: true })
    const everything = from(mod, aide, guest)
    const since = { mod: mod.now(), aide: aide.now(), lead: lead.now() }

    // Asking the staff for help does not give a nick up either.
    await star.run('/report Onlooker stands in my way', 'Onlooker')
    await aide.sees(`${NICK} reported Onlooker`, { since: since.aide })
    await lead.sees(`${REAL} reported Onlooker`, { since: since.lead })
    const reports = await mod.open('/admin reports', t('reports.gui.list.title'))
    assert.ok(reports.texts.some(text => text?.includes(NICK)), reports.texts.join(', '))
    await closeMenu(mod)
    for (const line of [`/report ${NICK} sings`, `/warn ${NICK} mind your tone`, `/mute ${NICK} 5m loud`, `/unmute ${NICK}`,
      `/chatmute ${NICK} 5m loud`, `/unmute ${NICK}`, `/freeze ${NICK} stand still`, `/unfreeze ${NICK}`, `/history ${NICK}`,
      `/admin notes ${NICK} add keep an eye on this one`, `/admin notes ${NICK}`, `/admin alts ${NICK}`, `/admin info ${NICK}`,
      '/admin punishment 1', `/heal ${NICK}`, `/feed ${NICK}`, `/extinguish ${NICK}`, `/fly ${NICK}`, `/fly ${NICK}`,
      `/admin gamemode survival ${NICK}`, `/speed walk 2 ${NICK}`, `/tphere ${NICK}`, `/admin tp ${NICK}`, `/admin tp ${NICK} Onlooker`,
      `/clearinv ${NICK} confirm`, `/admin backup ${NICK}`, `/admin whitelist add ${NICK}`, `/admin whitelist remove ${NICK}`,
      `/admin reports assign 1 ${NICK}`]) {
      await mod.run(line, NICK)
    }
    await aide.sees(t('moderation.notify.warn', 'Mod', NICK, 'mind your tone'), { since: since.aide })
    await lead.sees(t('moderation.notify.warn', 'Mod', REAL, 'mind your tone'), { since: since.lead })

    for (const [line, title] of [[`/punish ${NICK}`, t('moderation.gui.moderate.title', NICK)], [`/admin player ${NICK}`, NICK],
      [`/invsee ${NICK}`, NICK], [`/endersee ${NICK}`, NICK], [`/admin backups ${NICK}`, NICK]]) {
      await mod.open(line, title)
      await sleep(1_200) // Drawn again at least once.
      await closeMenu(mod)
    }
    for (const [module, title] of [['players', 'players.gui.home.title'], ['moderation', 'moderation.gui.home.title'],
      ['reports', 'reports.gui.list.title'], ['nick', 'nick.gui.title']]) {
      await mod.open('/admin', t('gui.main-menu.title'))
      await mod.menu.open(t(`menu.core.${module}.name`), t(title))
      await sleep(1_200)
    }
    // What a list calls by the nick is not found by the real name - a part of it, because the page repeats what is searched for.
    await mod.open('/admin', t('gui.main-menu.title'))
    await mod.menu.open(t('menu.core.moderation.name'), t('moderation.gui.home.title'))
    await mod.menu.open(t('moderation.gui.home.recent-count', ANY), t('moderation.gui.list.title.all'))
    let button = t('moderation.gui.list.search')
    for (const [typed, found] of [['rowan', t('moderation.gui.list.empty-filtered')], [NICK.toLowerCase(), new RegExp(` - ${NICK}$`)]]) {
      await mod.menu.click(button)
      const form = await mod.asked()
      form.submit({ [form.inputs[0].key]: typed })
      button = t('moderation.gui.list.searching', typed)
      await mod.menu.find(button)
      await mod.menu.find(found)
    }
    await mod.menu.close()

    // Gone, but not forgotten: the records must not say who it was either.
    await mod.run(`/freeze ${NICK} wait here`, NICK)
    star.leave()
    await mod.sees(t('moderation.enforcement.frozen-disconnect', NICK), { since: since.mod })
    await mod.run(`/history ${NICK}`, NICK)
    await mod.run(`/unfreeze ${NICK}`, NICK)
    const gone = mod.now()
    let back = await server.join(REAL)
    await until(() => mod.lists(NICK), { message: 'the nick to be back' })
    await mod.sees(t('moderation.notes.join-alert', NICK, 1), { since: gone })
    await mod.run(`/kick ${NICK} out`, NICK)
    await until(() => back.ended, { message: 'the kick' })
    back = await server.join(REAL)
    await until(() => mod.lists(NICK), { message: 'the nick to be back' })
    await mod.run(`/ban ${NICK} enough`, NICK)
    await until(() => back.ended, { message: 'the ban' })
    await mod.run(`/history ${NICK}`, NICK)
    await mod.run(`/report ${NICK} was here again`, NICK)
    await mod.open('/admin', t('gui.main-menu.title'))
    await mod.menu.click(t('gui.find-player.button'))
    const search = await mod.asked(t('gui.find-player.title'))
    search.submit({ [search.inputs[0].key]: NICK })
    await mod.menu.shown(NICK)
    await closeMenu(mod)
    await mod.run(`/unban ${NICK}`, NICK)
    assertUnknown(REAL, everything)

    await lead.run('/admin punishment 1', REAL)
    await server.command(`admin audit ${REAL}`, REAL)
    assert.match(await server.command(`history ${REAL}`, /enough/), /enough/)
  })

  scenario('asked for by the real name, a player with a nick is somebody who is not here', async () => {
    const [REAL, NICK] = ['Hazel_V', 'Nettle']
    const gone = await server.join('Gone_One')
    gone.leave()
    await nicked(REAL, NICK)
    const mod = await unknowing('Warden')
    const lead = await server.join('Knows_It', { op: true })
    const since = mod.packets.now()
    const texts = async (name, line) => (await answer(mod, `/${line.replace('NAME', name)}`)).text.replaceAll(name, 'NAME').replace(/#\d+/, '#1')

    for (const line of ['heal NAME', 'feed NAME', 'extinguish NAME', 'fly NAME', 'admin gamemode survival NAME', 'speed walk 2 NAME',
      'tphere NAME', 'admin tp NAME', 'admin tp NAME Warden', 'clearinv NAME confirm', 'invsee NAME', 'endersee NAME', 'kick NAME out',
      'admin info NAME', 'admin backup NAME', 'admin staff recover NAME', 'admin notes NAME',
      'history NAME', 'admin alts NAME', 'report NAME sings', 'admin reports assign 1 NAME']) {
      assert.equal(await texts(REAL, line), await texts('Gone_One', line), line)
    }
    // Paper's list of players is all that may name the nick here; an answer that did would tie the two together.
    await mod.open(`/admin player ${REAL}`, REAL)
    assert.ok(mod.menu.texts.some(text => text?.includes('Offline')), mod.menu.texts.join(', '))
    await stays(() => mod.packets.holding(NICK, since).length === 0, { duration: 1_500, message: () => `nothing about ${NICK}: ${mod.packets.holding(NICK, since)}` })
    for (const name of [REAL, NICK]) await lead.run(`/heal ${name}`, t('players.result.heal', ANY, ANY))
  })

  scenario('trying out names finds out nobody', async () => {
    const [REAL, NICK, HIDDEN, HIDDEN_NICK, LEFT, LEFT_NICK] = ['Ulric_V', 'Yarrow', 'Vera_V', 'Mallow', 'Edda_V', 'Fern']
    const gone = await server.join('Gone_One')
    gone.leave()
    await nicked(REAL, NICK)
    const vera = await server.join(HIDDEN, { permissions: ['nick.use', 'moderation.vanish'] })
    await vera.run(`/nick ${HIDDEN_NICK} own`, t('nick.set-own-skin', HIDDEN_NICK))
    await vera.run('/vanish', t('moderation.result.vanish-on'))
    await (await nicked(LEFT, LEFT_NICK)).quit()
    await server.permission('Prober', 'bypass.vanish', false)
    const mod = await unknowing('Prober')
    const vip = await server.join('Vip', { permissions: ['nick.use'] })
    const asked = async (player, line, name) => (await answer(player, line.replace('NAME', name))).text.replaceAll(name, 'NAME')

    const known = await asked(vip, '/nick NAME own', 'Gone_One')
    for (const name of [REAL, HIDDEN, LEFT]) assert.equal(await asked(vip, '/nick NAME own', name), known, name)
    assert.equal(await asked(vip, '/nick NAME own', HIDDEN_NICK), await asked(vip, '/nick NAME own', LEFT_NICK))
    await vip.run(`/nick ${NICK} own`, t('nick.name-in-use', NICK))

    const none = await asked(mod, '/unnick NAME', 'Gone_One')
    for (const name of [REAL, HIDDEN, LEFT]) assert.equal(await asked(mod, '/unnick NAME', name), none, name)
    const everything = from(mod, vip)
    for (const name of [NICK, HIDDEN_NICK, LEFT_NICK]) await mod.run(`/unnick ${name}`, t('nick.cleared-nick', name))
    assertUnknown(HIDDEN, everything)
    assertUnknown(LEFT, everything)
  })

  // The same date on two pages says that they are about the same player.
  scenario('the page of a nick has nothing in common with that of the account', async () => {
    const [REAL, NICK] = ['Dora_V', 'Sorrel']
    const star = await nicked(REAL, NICK)
    const id = star.bot.player.uuid
    const mod = await unknowing('Warden')
    const lead = await server.join('Lead', { op: true })
    const info = async (player, name) => {
      const since = player.now()
      await player.run(`/admin info ${name}`, t('commands.info.header', name, ANY))
      await server.tick()
      return player.messages.slice(since + 1).map(({ text }) => text)
    }
    const page = async name => {
      await mod.open(`/admin player ${name}`, name)
      await sleep(1_200)
      const texts = mod.menu.texts.join('\n')
      await closeMenu(mod)
      return texts
    }

    for (const here of [true, false]) {
      if (!here) await star.quit()
      const [nick, account] = [await info(mod, NICK), await info(mod, REAL)]
      assert.ok(nick.length > 0 && account.some(line => line.includes(id)))
      assert.deepEqual(nick.filter(line => account.includes(line)), [], here ? 'while they are here' : 'after they left')
      assert.ok(!nick.join().includes(id))
      assert.ok(!(await page(NICK)).includes(id))
      assert.ok((await page(REAL)).includes(id))
    }
    assert.ok((await info(lead, REAL)).some(line => line.includes(id)))
  })

  scenario('the staff chat has the nick for whoever may not look behind it, and the audit log has both', async () => {
    const [REAL, NICK] = ['Edgar_V', 'Fennel']
    const star = await server.join(REAL, { op: true })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    const mod = await unknowing('Scribe')
    const lead = await server.join('Lead', { op: true })
    const everything = from(mod)
    const since = [mod.now(), lead.now()]
    star.say('/sc hello staff')
    await mod.sees(t('chat.staff.format', NICK, 'hello staff'), { since: since[0] })
    await lead.sees(t('chat.staff.format', REAL, 'hello staff'), { since: since[1] })
    for (const line of [`/warn ${NICK} a`, `/heal ${NICK}`, `/freeze ${NICK} b`, `/admin notes ${NICK} add c`, `/admin whitelist add ${NICK}`]) {
      await mod.run(line, NICK)
    }
    assertUnknown(REAL, everything)
    const entries = await until(() => {
      const found = server.readDatabase(database => database.prepare("SELECT action_id AS action, target_display_name AS target, metadata FROM audit_log WHERE actor_name = 'Scribe'").all())
      return found.length >= 5 && found
    }, { message: 'the audit log' })
    for (const { action, target, metadata } of entries) {
      assert.equal(target, REAL, action)
      assert.equal(JSON.parse(metadata)['target-nick'], NICK, action)
    }
  })

  // Whoever joins is known by the real name, so that is what the list has to have - and nobody has to be told.
  scenario('a nick allowed during maintenance lets the player behind it in', async () => {
    const [REAL, NICK] = ['Maple_V', 'Clover']
    const star = await nicked(REAL, NICK)
    const mod = await unknowing('Doorkeeper')
    const lead = await server.join('Door_Lead', { op: true })
    const everything = from(mod)

    await mod.run(`/admin maintenance deny ${NICK}`, t('commands.maintenance.not-allowed', NICK))
    await mod.run(`/admin maintenance allow ${NICK}`, t('commands.maintenance.allow-added', NICK))
    await mod.run(`/admin maintenance allow ${NICK.toLowerCase()}`, t('commands.maintenance.already-allowed', NICK.toLowerCase()))
    await lead.run(`/admin maintenance allow ${NICK}`, t('commands.maintenance.already-allowed', REAL))
    await mod.run('/admin maintenance on kick', t('server.result.maintenance-on-kick', ANY, 1))
    await server.tick()
    assert.ok(star.online)
    await star.quit()
    const back = await server.join(REAL)
    await mod.run(`/admin maintenance deny ${NICK}`, t('commands.maintenance.allow-removed', NICK))
    await back.quit()
    assert.ok((await server.tryJoin(REAL)).refused, 'no longer allowed')

    // Whoever was sent away by the maintenance is offline, and the staff know the nick only.
    await mod.run(`/admin maintenance allow ${NICK}`, t('commands.maintenance.allow-added', NICK))
    await server.join(REAL)
    assertUnknown(REAL, everything)
    await lead.run('/admin maintenance list', REAL.toLowerCase())
    await mod.run('/admin maintenance off', t('server.result.maintenance-off'))
  })
})
