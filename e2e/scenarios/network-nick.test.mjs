import { ANY, assert, network, sleep, t, until } from '../lib/harness.mjs'

// Written from docs/user/modules/nick.md: the other servers know the nick, too, and who may not look behind it learns no
// more there. Every packet is searched, so the heads in the menus count.
network('network-nick', ({ lobby, survival, scenario }) => {
  /** What `/admin find` says about `name`. */
  const find = async (player, name) => (await player.replyTo(`/admin find ${name}`)).text
  /** Whether the lobby has noticed that somebody is on survival under `nick`. */
  const knows = async (player, nick) => (await find(player, nick)).includes('survival')

  scenario('a player with a nick on another server is known by the nick, also in the menus', async () => {
    const [REAL, NICK] = ['Willow_V', 'Lantern']
    // Known to the lobby by the real name from an earlier visit.
    await (await lobby.join(REAL)).quit()
    const star = await survival.join(REAL, { permissions: ['nick.use'] })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    const mod = await lobby.join('NetWarden', { op: true })
    await lobby.permission('NetWarden', 'nick.see', false)
    const lead = await lobby.join('NetLead', { op: true })
    await until(() => knows(mod, NICK), { message: 'the lobby to know the nick' })
    assert.equal((await find(mod, REAL)).replace(REAL, 'NAME'), (await find(mod, 'Never_Here')).replace('Never_Here', 'NAME'))
    const everything = mod.packets.now()

    const { menu } = mod
    await mod.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.network.name'), t('network.gui.title'))
    await menu.open(t('network.gui.server.name-online', 'survival'), t('network.gui.server-title', 'survival'))
    await menu.open(t('network.gui.player.name', NICK), t('network.gui.player.title', NICK))
    await menu.open(t('network.gui.player.profile'), NICK)
    await menu.find(t('network.gui.profile.on-server', 'survival'))
    await mod.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.players.name'), t('players.gui.home.title'))
    await menu.open(t('players.gui.home.online'), t('players.gui.online.title'))
    await menu.open(NICK, NICK)
    await sleep(1_200) // Drawn again at least once.
    await menu.close()
    await lobby.tick()

    await mod.run(`/warn ${NICK} mind your tone`, t('moderation.result.warn', NICK, 'mind your tone', ANY, ANY))
    await mod.run(`/history ${NICK}`, NICK)
    await mod.run(`/kick ${NICK} out`, NICK)
    await until(() => star.ended, { message: 'the kick' })
    assert.deepEqual(mod.packets.holding(REAL, everything), [])
    await lead.run(`/history ${REAL}`, REAL)
  })

  scenario('a nick one server still knew from somebody else is whose it is now', async () => {
    const [REAL, NICK, OTHER] = ['Boris_V', 'Bramble', 'Clara_V']
    const first = await lobby.join(REAL, { permissions: ['nick.use'] })
    await first.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    await first.die()
    await first.run('/unnick', t('nick.cleared', NICK))
    await first.quit()
    const star = await survival.join(REAL)
    const other = await survival.join(OTHER, { permissions: ['nick.use'] })
    await until(async () => (await other.replyTo(`/nick ${NICK} own`)).text.includes('with your own skin'),
      { message: 'survival to know that the nick is free' })
    const lead = await lobby.join('NetLead', { op: true })
    await until(() => knows(lead, NICK), { message: 'the lobby to know whose it is' })
    await lead.run(`/warn ${NICK} mind your tone`, OTHER)
    await lead.run(`/kick ${NICK} out`, OTHER)
    await until(() => other.ended, { message: 'the kick' })
    assert.ok(star.online)
  })

  // "Recently seen: just now", while nobody of that name is online anywhere.
  scenario('who plays on another server under a nick was last seen before that', async () => {
    const [REAL, NICK] = ['Poppy_V', 'Beacon']
    await (await lobby.join(REAL)).quit()
    await (await lobby.join('Anna_1')).quit()
    const mod = await lobby.join('NetMod', { op: true })
    await lobby.permission('NetMod', 'nick.see', false)
    const lead = await lobby.join('NetLead', { op: true })
    const recent = async player => {
      await player.open('/admin', t('gui.main-menu.title'))
      await player.menu.open(t('menu.core.players.name'), t('players.gui.home.title'))
      await player.menu.open(t('players.gui.tabs.recent'), t('players.gui.recently-seen.title'))
      await player.menu.find('Anna_1')
      const listed = player.menu.items.filter(({ name }) => [REAL, 'Anna_1'].includes(name))
      await player.menu.close()
      return listed
    }
    const star = await survival.join(REAL, { permissions: ['nick.use'] })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    await until(() => knows(lead, NICK), { message: 'the lobby to know them on survival' })
    assert.deepEqual((await recent(lead)).map(({ name }) => name), [REAL, 'Anna_1'])
    const read = await recent(mod)
    assert.deepEqual(read.map(({ name }) => name), ['Anna_1', REAL])
    assert.ok(!read[1].lore.join().includes(NICK))
  })

  scenario('whoever moves on right after joining keeps the nick, also where they may not have one', async () => {
    const [REAL, NICK] = ['Hazel_V', 'Hollyhock']
    const guest = await lobby.join('NetGuest')
    const first = await survival.join(REAL, { permissions: ['nick.use'] })
    await first.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    await first.quit()
    await sleep(6_000) // Longer than a server takes to notice that they have left.

    const everything = guest.packets.now()
    const there = await survival.join(REAL)
    const here = await lobby.join(REAL)
    there.leave()
    await until(() => guest.lists(NICK), { message: 'the nick on the lobby' })
    assert.ok(!here.saw(t('nick.lost-permission', NICK)))
    assert.deepEqual(guest.packets.holding(REAL, everything), [])
  })

  scenario('a nick on the maintenance list of the network lets the player behind it in on every server', async () => {
    const [REAL, NICK] = ['Aspen_V', 'Harbour']
    const star = await survival.join(REAL, { permissions: ['nick.use'] })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    const mod = await lobby.join('NetKeeper', { op: true })
    await lobby.permission('NetKeeper', 'nick.see', false)
    const everything = mod.packets.now()
    await until(() => knows(mod, NICK), { message: 'the lobby to know the nick' })

    await mod.run(`/admin maintenance network allow ${NICK}`, t('commands.maintenance.allow-added', NICK))
    await star.quit()
    await mod.run('/admin maintenance network on', t('server.result.network-maintenance-on', ANY, ANY))
    for (const server of [lobby, survival]) {
      await until(async () => (await server.tryJoin('Net_Stranger')).refused, { message: `${server.which} to be closed` })
      // Without it a nick ends when its player comes back, and the list knows nobody by it any more.
      const back = await server.join(REAL, { permissions: ['nick.use'] })
      await back.quit()
    }
    await mod.run(`/admin maintenance network deny ${NICK}`, t('commands.maintenance.allow-removed', NICK))
    await until(async () => (await survival.tryJoin(REAL)).refused, { message: 'survival to refuse who is no longer allowed' })
    await mod.run('/admin maintenance network off', t('server.result.network-maintenance-off'))
    assert.deepEqual(mod.packets.holding(REAL, everything), [])
  })
})
