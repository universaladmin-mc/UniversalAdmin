import { release } from '../lib/downloads.mjs'
import { assert, suite, t, until } from '../lib/harness.mjs'

/** The last version that kept the inventories of staff in the table staff_mode_snapshots. */
const OLD = '1.10.0'

suite('staff-mode-upgrade', { start: false, existing: true }, ({ server, scenario }) => {
  scenario(`who is in staff mode while the server is updated from ${OLD} gets everything back, once`, async () => {
    const before = await stopInStaffMode(server, 'UpdatedStaff')
    await everythingIsBack(server, 'UpdatedStaff', before)
  })
})

// As in a network that is updated server by server: the new version has been here before.
suite('staff-mode-upgrade-again', { existing: true }, ({ server, scenario }) => {
  scenario(`the same if the new version had run on this database already, before ${OLD}`, async () => {
    await server.join('AgainStaff')
    assert.ok(tables(server).includes('ua_staff_snapshots'), 'the new table is not there: this checks nothing')
    await server.stop()
    const before = await stopInStaffMode(server, 'AgainStaff')
    await everythingIsBack(server, 'AgainStaff', before)
  })
})

/** Runs the old version and stops it while the player is in staff mode. Returns what they had. */
async function stopInStaffMode (server, name) {
  server.install(await release(OLD))
  await server.start()
  const staff = await server.join(name, { op: true })
  const before = await server.equip(name)
  await staff.run('/staff', /staff mode/i)
  await until(async () => !(await server.nbt(name, 'Inventory')).includes('Old Friend'), { message: 'the tools' })
  await server.stop()
  // The log of the old version is not what is tested.
  server.takeProblems()
  assert.equal(waiting(server, 'staff_mode_snapshots'), 1, 'the old version did not keep the inventory: this checks nothing')
  return before
}

async function everythingIsBack (server, name, before) {
  server.install(process.env.E2E_PLUGIN_JAR)
  await server.start()
  const staff = await server.join(name)
  await staff.sees(t('moderation.enforcement.staffmode-recovered'), { since: 0 })
  assert.deepEqual(await server.belongings(name), before)
  assert.equal(await server.droppedItems(), 0, 'something is lying on the ground')
  for (const table of ['staff_mode_snapshots', 'ua_staff_snapshots']) {
    await until(() => waiting(server, table) === 0, { message: `the row in ${table} to be gone` })
  }
  const again = await staff.rejoin()
  await server.tick()
  assert.deepEqual(await server.belongings(name), before)
  assert.ok(!again.saw(t('moderation.enforcement.staffmode-recovered')), 'given back a second time')
}

function waiting (server, table) {
  return server.readDatabase(database => database.prepare(`SELECT COUNT(*) AS count FROM ${table}`).get().count)
}

function tables (server) {
  return server.readDatabase(database => database.prepare("SELECT name FROM sqlite_master WHERE type = 'table'").all().map(({ name }) => name))
}
