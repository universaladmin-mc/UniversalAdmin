import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'

suite('database-locked', ({ server, scenario }) => {
  scenario('while the database gives no answer nobody gets in, and afterwards everybody who may', async () => {
    await banned('LockedBanned')
    await withoutDatabase(async lasts => {
      // The first login waits for an answer, the ones after it are turned away sooner.
      while (lasts()) {
        const logins = await Promise.all(['LockedGuest', 'LockedBanned'].map(name => server.tryJoin(name)))
        for (const login of logins) {
          assert.ok(login.refused, `${login.name} got in`)
          assert.ok(appearsIn(t('login.unchecked'), login.refused), `${login.name} was told: ${login.refused}`)
        }
      }
    })
    await until(async () => !(await server.tryJoin('LockedGuest')).refused, { timeout: 30_000, message: 'the login to work again' })
    assert.match((await server.tryJoin('LockedBanned')).refused, /ban evasion/)
  })

  scenario('with "allow" everybody gets in unchecked, and the ban counts again once the database answers', async () => {
    await banned('AllowedBanned')
    await server.command('admin settings set database.when-login-check-fails allow',
      t('settings.changed', t('settings.entry.database.when-login-check-fails.name'), ANY, ANY))
    await withoutDatabase(async () => {
      const logins = await Promise.all(['AllowedGuest', 'AllowedBanned'].map(name => server.tryJoin(name)))
      for (const login of logins) assert.equal(login.refused, null, `${login.name} was refused: ${login.refused}`)
      assert.ok(server.log.some(({ text }) => text.includes('Let AllowedBanned in unchecked')), 'the log does not say who got in unchecked')
    })
    server.players.get('AllowedBanned').leave()
    await until(async () => /ban evasion/.test((await server.tryJoin('AllowedBanned')).refused), { timeout: 30_000, message: 'the ban to count again' })
  })

  scenario('staff mode right after joining, before the database has answered: "try again", and nothing is lost', async () => {
    await server.query('admin settings set database.when-login-check-fails allow')
    let staff = await server.join('SlowStaff', { op: true })
    const before = await server.equip('SlowStaff')
    await staff.quit()
    await withoutDatabase(async () => {
      staff = await server.join('SlowStaff')
      await staff.run('/staff', t('moderation.action.staffmode-recovering'))
      assert.deepEqual(await server.belongings('SlowStaff'), before)
    })
    await staff.enterStaffMode()
    await until(async () => !(await server.nbt('SlowStaff', 'Inventory')).includes('Old Friend'), { message: 'the tools' })
    await staff.run('/staff', t('moderation.result.staffmode-exit'))
    assert.deepEqual(await server.belongings('SlowStaff'), before)
  })

  async function banned (name) {
    // Only who has been here can be punished.
    for (const player of ['LockedTarget', name]) await (await server.join(player)).quit()
    await server.command(`ban ${name} ban evasion`, t('moderation.result.ban', name, 'ban evasion'))
  }

  /**
   * Runs `during` while nothing the plugin asks the database is answered; the server itself goes on.
   * `lasts()` tells it whether its ten seconds are not over yet.
   */
  async function withoutDatabase (during) {
    const lock = server.lockDatabase()
    const since = server.log.length
    try {
      // Each of these waits five seconds to be written and then gives up: enough to keep the connection busy.
      for (let i = 0; i < 8; i++) server.console(`warn LockedTarget waiting ${i}`)
      server.allowed.push(/^\[UniversalAdmin\] Action core:moderation\.warn failed: .*Failed to save punishment/)
      // Before they are written they look the player up, and between two of those a login would be answered.
      // Once the first one has given up, all the others only wait to be written.
      await until(() => server.log.slice(since).some(({ text }) => text.includes('Failed to save punishment')), { message: 'the first one to give up' })
      const end = Date.now() + 10_000
      await during(() => Date.now() < end)
      const asked = Date.now()
      await server.tick()
      assert.ok(Date.now() - asked < 2_000, 'the server stands still')
    } finally {
      lock.release()
    }
  }
})
