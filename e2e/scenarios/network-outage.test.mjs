import { appearsIn, assert, joinKnown, network, sleep, t, until } from '../lib/harness.mjs'

const AWAY = 'The database cannot be reached: '
const BACK = /^\[UniversalAdmin\] The database answers again, after (\d+) seconds\. What failed meanwhile \(\d+\): /
/** What did not happen meanwhile, one line each. A stack trace fails the scenario, whoever it comes from. */
const SAID_MEANWHILE = [
  / - the database cannot be reached$/,
  /^\[UniversalAdmin\] Action [\w:.-]+ failed: [^\n]*$/
]

// Written from docs/user/database.md, "When the database stops answering", and docs/user/network.md.
network('network-outage', ({ lobby, survival, scenario }) => {
  scenario('one server loses the database: who plays there stays, nobody else gets in, the other server goes on', async () => {
    const mod = await survival.join('OutMod', { op: true })
    const staying = await joinKnown(lobby, 'OutStaying', mod)
    const griefer = await joinKnown(lobby, 'OutGriefer', mod)
    const log = lobby.log.length
    const cut = Date.now()

    await withoutDatabase([lobby], async () => {
      const refused = (await lobby.tryJoin('OutNew')).refused
      assert.ok(refused && appearsIn(t('login.unchecked'), refused), `OutNew was told: ${refused}`)
      await survival.join('OutNew')
      await until(() => said(lobby, AWAY, log).length, { timeout: 60_000, message: 'the log to say that the database is away' })
      // Longer than a server may be silent before the others take it for offline.
      await until(async () => (await survival.query('admin network')).split('\n').some(line => line.includes('lobby') && /offline/i.test(line)),
        { timeout: 40_000, interval: 1_000, message: 'survival to show the lobby as offline' })
      await mod.run('/ban OutGriefer burned the village', t('moderation.result.ban', 'OutGriefer', 'burned the village'))
      const asked = Date.now()
      await lobby.tick()
      assert.ok(Date.now() - asked < 2_000, 'the lobby stands still')
      assert.ok(staying.online && griefer.online, 'somebody online was disconnected')
    })

    await until(() => said(lobby, BACK, log).length, { timeout: 40_000, message: 'the log to say that the database is back' })
    // From the first attempt on, not from the first one that has given up after ten seconds.
    const seconds = Number(BACK.exec(said(lobby, BACK, log)[0].text)[1])
    const real = (Date.now() - cut) / 1000
    assert.ok(seconds > real - 5 && seconds <= real, `an outage of ${real} seconds is said to be one of ${seconds}`)

    // The lobby catches up with what it missed, without anybody doing anything.
    await until(() => !griefer.online, { timeout: 40_000, message: 'the lobby to catch up with the ban' })
    assert.match(await griefer.kicked(), /burned the village/)
    assert.ok(staying.online)
    await letsIn(lobby, 'OutNew')
    assert.match((await lobby.tryJoin('OutGriefer')).refused, /burned the village/)
    for (const line of [AWAY, BACK]) assert.equal(said(lobby, line, log).length, 1, `one line for one outage: ${line}`)
    for (const own of ['Network mode: ', 'universaladmin-pool']) {
      assert.deepEqual(said(lobby, own, log).map(({ text }) => text), [], 'more than one message for one outage')
    }
  })

  scenario('a command while the database is away says that it did not work, and works afterwards', async () => {
    const mod = await lobby.join('FailMod', { op: true })
    const guest = await lobby.join('FailGuest')
    const log = lobby.log.length
    await withoutDatabase([lobby], async () => {
      // Before the first one has given up waiting for a connection, but not with one that was in use a moment ago: the pool
      // hands that out without a look, and the doctor knows at once that it is dead.
      await sleep(1_000)
      mod.say('/admin doctor')
      await until(() => said(lobby, 'Doctor: ', log).length, { timeout: 30_000, message: 'the doctor to have looked' })
      await until(() => said(lobby, AWAY, log).length, { timeout: 30_000, message: 'the log to say that the database is away' })
      for (const check of ['core:database', 'core:network']) assert.equal(said(lobby, check, log).length, 1, `one line about ${check}`)
      const since = guest.now()
      const asked = Date.now()
      await mod.run('/warn FailGuest first try', t('command.error.internal'), { timeout: 45_000 })
      assert.ok(Date.now() - asked < 20_000, `the answer took ${Date.now() - asked} ms`)
      assert.ok(!guest.saw('first try', since), 'the player was told of a warning that does not exist')
    })
    await letsIn(lobby, 'FailOther')
    const since = guest.now()
    await mod.run('/warn FailGuest second try', t('moderation.result.warn', 'FailGuest', 'second try'))
    await guest.sees(/second try/, { since })
    const before = mod.now()
    await mod.run('/history FailGuest', /second try/)
    assert.ok(!mod.saw('first try', before), mod.transcript(before))
  })

  scenario('the database itself is restarted: both servers find back to it and to each other', async () => {
    const mod = await lobby.join('BothMod', { op: true })
    await (await joinKnown(survival, 'BothGuest', mod)).quit()
    await withoutDatabase([lobby, survival], () => sleep(12_000))
    for (const server of [lobby, survival]) await letsIn(server, 'BothOther')
    const guest = await joinKnown(survival, 'BothGuest', mod)
    await mod.run('/kick BothGuest good night', t('moderation.result.kick', 'BothGuest', 'good night'))
    assert.match(await guest.kicked(), /good night/)
  })

  /** Runs `during` while these servers do not reach the database. */
  async function withoutDatabase (servers, during) {
    for (const server of servers) {
      SAID_MEANWHILE.forEach(pattern => server.allowError(pattern))
      await server.line.cut()
    }
    try {
      await during()
    } finally {
      for (const server of servers) await server.line.open()
    }
  }

  async function letsIn (server, name) {
    await until(async () => !(await server.tryJoin(name)).refused, { timeout: 40_000, interval: 500, message: `${server.which} to let ${name} in` })
  }

  function said (server, line, since) { return server.log.slice(since).filter(entry => appearsIn(line, entry.text)) }
})
