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
    // From then on the server knows the player by both names.
    await server.query(`kill ${REAL}`)
    await until(async () => (await server.query(`data get entity ${NICK} Health`)).includes('20.0'), { message: 'the respawn' })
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
      `/clearinv ${NICK} confirm`, `/admin backup ${NICK}`, `/admin whitelist add ${NICK}`, `/admin whitelist remove ${NICK}`]) {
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
    await mod.menu.close()

    // Gone, but not forgotten: the records must not say who it was either.
    await mod.run(`/freeze ${NICK} wait here`, NICK)
    star.leave()
    await mod.sees(t('moderation.enforcement.frozen-disconnect', NICK), { since: since.mod })
    await mod.run(`/history ${NICK}`, NICK)
    await mod.run(`/unfreeze ${NICK}`, NICK)
    let back = await server.join(REAL)
    await until(() => mod.lists(NICK), { message: 'the nick to be back' })
    await mod.run(`/kick ${NICK} out`, NICK)
    await until(() => back.ended, { message: 'the kick' })
    back = await server.join(REAL)
    await until(() => mod.lists(NICK), { message: 'the nick to be back' })
    await mod.run(`/ban ${NICK} enough`, NICK)
    await until(() => back.ended, { message: 'the ban' })
    await mod.run(`/history ${NICK}`, NICK)
    await mod.run(`/report ${NICK} was here again`, NICK)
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
      'history NAME', 'admin alts NAME', 'report NAME sings']) {
      assert.equal(await texts(REAL, line), await texts('Gone_One', line), line)
    }
    // Paper's list of players is all that may name the nick here; an answer that did would tie the two together.
    await mod.open(`/admin player ${REAL}`, REAL)
    assert.ok(mod.menu.texts.some(text => text?.includes('Offline')), mod.menu.texts.join(', '))
    await stays(() => mod.packets.holding(NICK, since).length === 0, { duration: 1_500, message: () => `nothing about ${NICK}: ${mod.packets.holding(NICK, since)}` })
    for (const name of [REAL, NICK]) await lead.run(`/heal ${name}`, t('players.result.heal', ANY, ANY))
  })
})
