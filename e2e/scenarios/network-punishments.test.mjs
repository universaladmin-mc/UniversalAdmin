import { ANY, assert, joinKnown, network, stays, t, until } from '../lib/harness.mjs'

// Written from docs/user/network.md: "Bans, mutes, warnings, kicks and freezes work everywhere at once".
network('network-punishments', ({ lobby, survival, database, schema, scenario }) => {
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

  scenario('a kick reaches somebody who has only just changed servers, and nobody who has left', async () => {
    const mod = await lobby.join('HopMod', { op: true })
    // The lobby still takes them for its own: the list of players is up to five seconds old.
    await (await joinKnown(lobby, 'HopGuest', mod)).quit()
    const guest = await survival.join('HopGuest')
    // Until survival has written that, they are nowhere, and nobody can know better.
    await until(async () => (await rows("SELECT server FROM ua_network_players WHERE name = 'HopGuest'"))[0]?.server === 'survival', { message: 'survival to report who came' })
    await mod.run('/kick HopGuest not so fast', t('moderation.result.kick', 'HopGuest', 'not so fast'))
    assert.match(await guest.kicked(), /not so fast/)

    await (await joinKnown(survival, 'HopLeaver', mod)).quit()
    await until(async () => !(await rows("SELECT name FROM ua_network_players WHERE name = 'HopLeaver'")).length, { message: 'survival to report who left' })
    await mod.run('/kick HopLeaver too late', t('moderation.action.offline'))
    assert.deepEqual(await rows("SELECT id FROM punishments WHERE target_last_known_name = 'HopLeaver'"), [], 'a kick that did not happen is on record')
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

  scenario('a punishment has the same number everywhere, and can be lifted by it on the other server', async () => {
    const mod = await lobby.join('NumMod', { op: true })
    const other = await survival.join('NumOther', { op: true, permissions: ['moderation.notify'] })
    const guest = await joinKnown(survival, 'NumGuest', mod)
    const since = other.now()
    const cheating = numberIn(await mod.run('/ban NumGuest cheating', t('moderation.result.ban', 'NumGuest', 'cheating')))
    assert.equal(numberIn(await guest.kicked()), cheating, 'the number on the ban screen')
    assert.equal(numberIn(await other.sees(/cheating/, { since })), cheating, 'the number in the notice on the other server')
    const spam = numberIn(await mod.run('/ban NumGuest 1h spam', t('moderation.result.tempban', 'NumGuest', 'spam')))
    await other.run(`/admin punishment ${spam}`, t('moderation.punishment.reason', 'spam'))

    // One of two bans, lifted where it was not issued: the other one stays on both.
    await other.run(`/admin punishment ${spam} lift`, t('moderation.result.unban-others', 'NumGuest', spam, `#${cheating}`))
    for (const server of [lobby, survival]) {
      const refused = (await server.tryJoin('NumGuest')).refused
      assert.match(refused, /cheating/, server.which)
      assert.equal(numberIn(refused), cheating, server.which)
    }
    await other.run(`/admin punishment ${cheating} lift`, t('moderation.result.unban', 'NumGuest', 1))
    await mod.run(`/admin punishment ${cheating} lift`, t('moderation.punishment.nothing-to-lift', cheating))
    for (const server of [lobby, survival]) await (await server.join('NumGuest')).quit()
  })

  scenario('a warning for somebody who is offline is told once, on whichever server they join first', async () => {
    const mod = await lobby.join('OffMod', { op: true })
    const told = t('moderation.notice.warned', ANY, 'blocked the portal')
    await (await joinKnown(lobby, 'OffGuest', mod)).quit()
    const other = await survival.join('OffOther', { op: true })
    const since = other.now()
    await mod.run('/warn OffGuest blocked the portal', t('moderation.result.warn', 'OffGuest', 'blocked the portal'))
    // Whoever joins before the message is through is simply told at once, like anybody online.
    await other.sees(/blocked the portal/, { since })
    let guest = await survival.join('OffGuest')
    await guest.playAWhile()
    await guest.sees(told, { since: 0 })
    await mod.run('/history OffGuest', t('commands.history.seen.shown', ANY))
    await guest.quit()
    guest = await lobby.join('OffGuest')
    await guest.playAWhile()
    assert.ok(!guest.saw('blocked the portal', 0), `told twice:\n${guest.transcript(0)}`)
  })

  scenario('whoever read a warning when it came does not get it again on the other server', async () => {
    const mod = await lobby.join('ReadMod', { op: true })
    let guest = await joinKnown(survival, 'ReadGuest', mod)
    await guest.playAWhile()
    const since = guest.now()
    await mod.run('/warn ReadGuest too many signs', t('moderation.result.warn', 'ReadGuest', 'too many signs'))
    await guest.sees(t('moderation.enforcement.warned', 'too many signs'), { since })
    await guest.playAWhile()
    await guest.quit()
    guest = await lobby.join('ReadGuest')
    await guest.playAWhile()
    assert.ok(!guest.saw('too many signs', 0), `told twice:\n${guest.transcript(0)}`)
  })

  async function rows (sql) { return (await database.query(sql, schema)).filter(row => row.length) }

  function numberIn (text) {
    const number = /#(\d+)/.exec(text)?.[1]
    assert.ok(number, `no number in "${text}"`)
    return number
  }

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
