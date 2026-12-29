import { ANY, appearsIn, assert, joinKnown, network, t, until } from '../lib/harness.mjs'
import { ANNOUNCEMENT, AT_FOUR, EVERY_MINUTE, planTask } from '../lib/tasks.mjs'

// What stays a matter of each server although they share one database: inventories and running a task.
network('network-own', ({ lobby, survival, scenario }) => {
  scenario('an inventory that a crash left in staff mode on one server is not handed out on the other', async () => {
    let staff = await lobby.join('OwnStaff', { op: true })
    const there = await lobby.equip('OwnStaff')
    await staff.enterStaffMode()
    await lobby.query('save-all flush')
    lobby.kill()
    await lobby.exited

    // The other server goes on, knows nothing of this inventory and has staff mode of its own.
    staff = await survival.join('OwnStaff', { op: true })
    await survival.query('give OwnStaff minecraft:bread 3')
    const here = await survival.belongings('OwnStaff')
    assert.notDeepEqual(here, there)
    await staff.enterStaffMode()
    assert.ok(!staff.saw(t('moderation.enforcement.staffmode-recovered'), 0), staff.transcript(0))
    await staff.run('/staff', t('moderation.result.staffmode-exit'))
    assert.deepEqual(await survival.belongings('OwnStaff'), here)
    await staff.quit()

    await lobby.start()
    staff = await lobby.join('OwnStaff')
    await staff.sees(t('moderation.enforcement.staffmode-recovered'), { since: 0 })
    const { XpP: progress, ...back } = await lobby.belongings('OwnStaff')
    const { XpP: progressBefore, ...before } = there
    assert.deepEqual(back, before)
    // MySQL hands out a FLOAT with six digits, 0.16129 for 0.16129032: far less than one point of experience.
    assert.ok(Math.abs(Number.parseFloat(progress) - Number.parseFloat(progressBefore)) < 0.00001, `${progress} instead of ${progressBefore}`)
  })

  scenario('a task for one server runs there, a task for every server once on each', async () => {
    const admin = await lobby.join('TaskAdmin', { op: true, permissions: ['schedule.network'] })
    const other = await joinKnown(survival, 'TaskGuest', admin)
    const since = { lobby: admin.now(), survival: other.now() }
    await planTask(admin, ANNOUNCEMENT, { task_name: 'Everywhere', texts: 'news for all', task_server: '*' }, EVERY_MINUTE)
    await planTask(admin, ANNOUNCEMENT, { task_name: 'Only there', texts: 'news for survival', task_server: 'survival' }, EVERY_MINUTE)

    await Promise.all([admin.sees('news for all', { since: since.lobby, timeout: 80_000 }),
      ...['news for all', 'news for survival'].map(text => other.sees(text, { since: since.survival, timeout: 80_000 }))])
    await lobby.tick()
    await survival.tick()
    assert.equal(count(other, 'news for all', since.survival), 1, other.transcript(since.survival))
    assert.ok(!admin.saw('news for survival', since.lobby), admin.transcript(since.lobby))

    // Switched off on one server, both stop.
    for (const [id, name] of [['everywhere', 'Everywhere'], ['only-there', 'Only there']]) {
      await survival.command(`admin schedule disable ${id}`, t('schedule.done.disabled', name))
      await listed(lobby, name, t('commands.schedule.off'))
    }
  })

  scenario('without the permission for the network staff only deal with tasks of their own server', async () => {
    const here = await lobby.join('MineHere', { op: true })
    const there = await survival.join('MineThere', { op: true })
    // Whoever may not choose is not asked: the task is for the server they are on.
    await planTask(here, ANNOUNCEMENT, { task_name: 'Of the lobby', texts: 'hello' }, AT_FOUR)
    await planTask(there, ANNOUNCEMENT, { task_name: 'Of survival', texts: 'hello' }, AT_FOUR)
    await listed(survival, 'Of the lobby', t('commands.schedule.elsewhere', 'lobby'))
    await listed(lobby, 'Of survival', t('commands.schedule.elsewhere', 'survival'))
    for (const [player, id] of [[here, 'of-survival'], [there, 'of-the-lobby']]) {
      await player.run(`/admin schedule disable ${id}`, t('schedule.error.other-servers', 'universaladmin.schedule.network'))
    }
    // Running it now is a matter of the server it belongs to, whoever asks.
    await here.run('/admin schedule run of-survival', t('schedule.error.other-server', 'survival'))
    await here.run('/admin schedule disable of-the-lobby', t('schedule.done.disabled', 'Of the lobby'))
  })

  /** What one server changes the others take over within seconds. */
  async function listed (server, name, state) {
    let list
    await until(async () => {
      list = await server.query('admin schedule list')
      return appearsIn(t('commands.schedule.entry', ANY, name, ANY, state), list)
    }, { interval: 500, message: () => `${server.which} to list ${name} as "${state}". ${list}` })
  }

  function count (player, text, since) {
    return player.transcript(since).split('\n').filter(line => line.includes(text)).length
  }
})
