import { ANY, assert, joinKnown, network, stays, t, until } from '../lib/harness.mjs'

// Written from docs/user/network.md: "Bans, mutes, warnings, kicks and freezes work everywhere at once".
network('network-punishments', ({ lobby, survival, scenario }) => {
  scenario('the servers know each other', async () => {
    for (const [here, there] of [[lobby, survival], [survival, lobby]]) {
      await until(async () => (await here.query('admin network')).includes(there.which), { timeout: 30_000, message: `${there.which} in the list on ${here.which}` })
    }
    await joinKnown(survival, 'KnowGuest', await lobby.join('KnowMod', { op: true }))
  })

  scenario('a ban removes the player from the other server, refuses them on both, and can be lifted from there', async () => {
    const mod = await lobby.join('BanMod', { op: true })
    const guest = await joinKnown(survival, 'BanGuest', mod)
    await mod.run('/ban BanGuest griefing the spawn', t('moderation.result.ban', 'BanGuest', 'griefing the spawn'))
    assert.match(await guest.kicked(), /griefing the spawn/)
    for (const server of [lobby, survival]) assert.match((await server.tryJoin('BanGuest')).refused, /griefing the spawn/, server.name)

    const other = await survival.join('BanOther', { op: true })
    await other.run('/unban BanGuest', t('moderation.result.unban', 'BanGuest', 1))
    for (const server of [survival, lobby]) await (await server.join('BanGuest')).quit()
  })

  scenario('a temporary ban ends on both servers', async () => {
    const mod = await lobby.join('TempMod', { op: true })
    const guest = await joinKnown(survival, 'TempGuest', mod)
    await mod.run('/ban TempGuest 12s cooling down', t('moderation.result.tempban', 'TempGuest', 'cooling down', ANY))
    await guest.kicked()
    assert.match((await lobby.tryJoin('TempGuest')).refused, /cooling down/)
    for (const server of [survival, lobby]) {
      await until(async () => !(await server.tryJoin('TempGuest')).refused, { timeout: 20_000, message: `the ban to end on ${server.name}` })
      await server.players.get('TempGuest').quit()
    }
  })

  scenario('a kick disconnects from the other server, and the player may come back', async () => {
    const mod = await lobby.join('KickMod', { op: true })
    const guest = await joinKnown(survival, 'KickGuest', mod)
    await mod.run('/kick KickGuest calm down', t('moderation.result.kick', 'KickGuest', 'calm down'))
    assert.match(await guest.kicked(), /calm down/)
    await survival.join('KickGuest')
  })

  scenario('a mute silences on the other server until it is lifted there', async () => {
    const mod = await lobby.join('MuteMod', { op: true })
    const guest = await joinKnown(survival, 'MuteGuest', mod)
    const listener = await survival.join('MuteListener', { op: true })
    let since = guest.now()
    await mod.run('/mute MuteGuest insults', t('moderation.result.mute', 'MuteGuest', 'insults'))
    await guest.sees(t('moderation.enforcement.muted-permanent', 'insults'), { since })
    since = listener.now()
    await guest.run('can anybody hear me', t('moderation.enforcement.muted-permanent', 'insults'))
    await survival.query('say all quiet')
    await listener.sees('all quiet', { since })
    assert.ok(!listener.saw('can anybody hear me', since), listener.transcript(since))

    // Lifted on the server where the player is, the other one has to learn it as well.
    await listener.run('/unmute MuteGuest', t('moderation.result.unmute', 'MuteGuest', 1))
    await guest.quit()
    const back = await lobby.join('MuteGuest')
    since = mod.now()
    back.say('now you can')
    await mod.sees('now you can', { since })
  })

  scenario('a warning is read on the other server', async () => {
    const mod = await lobby.join('WarnMod', { op: true })
    const guest = await joinKnown(survival, 'WarnGuest', mod)
    const since = guest.now()
    await mod.run('/warn WarnGuest no caps please', t('moderation.result.warn', 'WarnGuest', 'no caps please'))
    await guest.sees(/no caps please/, { since })
  })

  scenario('a freeze holds the player on the other server, follows them, and is lifted from anywhere', async () => {
    const mod = await lobby.join('FreezeMod', { op: true })
    let guest = await joinKnown(survival, 'FreezeGuest', mod)
    let since = guest.now()
    await mod.run('/freeze FreezeGuest please wait', t('moderation.result.freeze', 'FreezeGuest', 'please wait'))
    await guest.sees(t('moderation.freeze.title'), { since, position: 'title' })
    await frozen(guest)

    await guest.quit()
    guest = await lobby.join('FreezeGuest')
    await guest.sees(t('moderation.freeze.title'), { since: 0, position: 'title' })
    await frozen(guest)

    const other = await survival.join('FreezeOther', { op: true })
    await other.run('/unfreeze FreezeGuest', t('moderation.result.unfreeze', 'FreezeGuest'))
    await until(() => help(guest), { message: 'the player to be free again' })
  })

  scenario('staff on the other server are told, with the name of the server', async () => {
    const mod = await lobby.join('TellMod', { op: true })
    const staff = await survival.join('TellStaff', { permissions: ['moderation.notify'] })
    const bystander = await survival.join('TellGuest')
    const since = { staff: staff.now(), bystander: bystander.now() }
    await lobby.join('TellTarget')
    await mod.run('/warn TellTarget spamming signs', t('moderation.result.warn', 'TellTarget', 'spamming signs'))
    const notice = await staff.sees(/spamming signs/, { since: since.staff })
    for (const part of ['lobby', 'TellMod', 'TellTarget']) assert.ok(notice.includes(part), `"${part}" is not in "${notice}"`)
    assert.ok(!bystander.saw('spamming signs', since.bystander), 'a guest was told')
    await mod.run('/history TellTarget', /spamming signs/)
  })

  /** A frozen player gets no answer to a command. */
  async function frozen (player) {
    const since = player.now()
    player.say('/help')
    await stays(() => !player.saw(/help/i, since), { message: `${player.name} to be frozen` })
  }

  async function help (player) {
    const since = player.now()
    player.say('/help')
    await player.server.tick()
    return player.saw(/help/i, since)
  }
})
