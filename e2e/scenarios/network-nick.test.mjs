import { ANY, assert, network, sleep, t, until } from '../lib/harness.mjs'

// Written from docs/user/modules/nick.md: the other servers know the nick, too, and who may not look behind it learns no
// more there. Every packet is searched, so the heads in the menus count.
network('network-nick', ({ lobby, survival, scenario }) => {
  scenario('a player with a nick on another server is known by the nick, also in the menus', async () => {
    const [REAL, NICK] = ['Willow_V', 'Lantern']
    // Known to the lobby by the real name from an earlier visit.
    await (await lobby.join(REAL)).quit()
    const star = await survival.join(REAL, { permissions: ['nick.use'] })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    const mod = await lobby.join('NetWarden', { op: true })
    await lobby.permission('NetWarden', 'nick.see', false)
    const lead = await lobby.join('NetLead', { op: true })
    const find = async name => {
      const since = mod.now()
      mod.say(`/admin find ${name}`)
      await until(() => mod.now() > since, { message: `an answer about ${name}` })
      return mod.messages[since].text
    }
    await until(async () => (await find(NICK)).includes('survival'), { message: 'the lobby to know the nick' })
    assert.equal((await find(REAL)).replace(REAL, 'NAME'), (await find('Never_Here')).replace('Never_Here', 'NAME'))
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

  scenario('a nick on the maintenance list of the network lets the player behind it in on every server', async () => {
    const [REAL, NICK] = ['Aspen_V', 'Harbour']
    const star = await survival.join(REAL, { permissions: ['nick.use'] })
    await star.run(`/nick ${NICK} own`, t('nick.set-own-skin', NICK))
    const mod = await lobby.join('NetKeeper', { op: true })
    await lobby.permission('NetKeeper', 'nick.see', false)
    const everything = mod.packets.now()
    const known = async () => {
      const since = mod.now()
      mod.say(`/admin find ${NICK}`)
      await until(() => mod.now() > since, { message: 'an answer' })
      return mod.messages[since].text.includes('survival')
    }
    await until(known, { message: 'the lobby to know the nick' })

    await mod.run(`/admin maintenance network allow ${NICK}`, t('commands.maintenance.allow-added', NICK))
    await star.quit()
    await mod.run('/admin maintenance network on', t('server.result.network-maintenance-on', ANY, ANY))
    for (const server of [lobby, survival]) {
      await until(async () => (await server.tryJoin('Net_Stranger')).refused, { message: `${server.which} to be closed` })
      const back = await server.join(REAL)
      await back.quit()
    }
    await mod.run(`/admin maintenance network deny ${NICK}`, t('commands.maintenance.allow-removed', NICK))
    await until(async () => (await survival.tryJoin(REAL)).refused, { message: 'survival to refuse who is no longer allowed' })
    await mod.run('/admin maintenance network off', t('server.result.network-maintenance-off'))
    assert.deepEqual(mod.packets.holding(REAL, everything), [])
  })
})
