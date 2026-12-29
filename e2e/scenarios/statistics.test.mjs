import { execFileSync } from 'node:child_process'
import { copyFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { after } from 'node:test'
import { extensionJar, OTHER, official } from '../lib/extension.mjs'
import { assert, sleep, suite, until } from '../lib/harness.mjs'
import { missing, Statistics } from '../lib/statistics.mjs'

const FIELDS = ['installationId', 'javaMajorVersion', 'maxPlayers', 'minecraftVersion', 'onlinePlayers', 'pluginId', 'pluginVersion']
const MINUTE = 60_000

// In real time, with nothing sped up. The shortest interval there is: UniversalAdmin reports itself after 5 to 7.5 minutes,
// an extension after 6 to 11, and another minute for every one that is due at the same time.
suite('statistics', { start: false, config: { 'telemetry.interval': '5m' } }, ({ server, scenario }) => {
  const statistics = missing ? null : new Statistics()
  after(() => statistics?.stop())

  /** Whether the thread runs that sends them. */
  const threadRuns = () => execFileSync(join(dirname(process.env.E2E_JAVA), 'jcmd'), [String(server.process.pid), 'Thread.print'],
    { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 }).includes('"UniversalAdmin-telemetry"')

  scenario('switched off, nothing at all is sent', async () => {
    await statistics.start()
    server.flags = statistics.flags
    for (const extension of [official('vault', 'UniversalAdminVault'), official('tab', 'UniversalAdminTAB'), OTHER]) {
      copyFileSync(extensionJar(extension, '1.2.3'), join(server.folder, 'plugins', `${extension.name}.jar`))
    }
    copyFileSync(extensionJar(official('worldguard', 'UniversalAdminWorldGuard'), '1.2.3', { silent: true }),
      join(server.folder, 'plugins', 'SomebodysOwnWorldGuard.jar'))
    assert.equal(server.config('telemetry.enabled'), false)
    await server.start()
    assert.equal(threadRuns(), false)
    await sleep(8 * MINUTE)
    assert.equal(threadRuns(), false)
    assert.equal(statistics.wasContacted, false)
    assert.equal(server.exists('plugins/UniversalAdmin/installation-id.yml'), false)
    assert.deepEqual((await statistics.numbers()).plugins, [])
    await server.stop()
  }, { skip: missing, times: 4 })

  scenario('UniversalAdmin and each official extension are reported on their own, and counted once', async () => {
    server.configure({ 'telemetry.enabled': true })
    await server.start()
    await server.join('Counted')
    assert.equal(threadRuns(), true)
    const of = plugin => statistics.heartbeats.find(({ body }) => body.pluginId === plugin)
    const plugins = ['universaladmin', 'universaladmin-tab', 'universaladmin-vault']
    await until(() => plugins.every(of), { timeout: 13 * MINUTE, interval: 1_000, message: () => `a heartbeat of each: ${JSON.stringify(statistics.heartbeats)}` })

    assert.deepEqual([...new Set(statistics.heartbeats.map(({ body }) => body.pluginId))].sort(), plugins, 'nobody else\'s extension')
    for (const { agent, body, status } of statistics.heartbeats) {
      assert.equal(status, 204)
      assert.deepEqual(Object.keys(body).sort(), FIELDS)
      assert.equal(agent, body.pluginId)
      assert.equal(body.pluginVersion, body.pluginId === 'universaladmin' ? process.env.E2E_PLUGIN_VERSION : '1.2.3')
      assert.equal(body.onlinePlayers, 1)
    }
    assert.equal(new Set(plugins.map(plugin => of(plugin).body.installationId)).size, 3, 'one id for several plugins')
    assert.ok(Math.abs(of('universaladmin-tab').at - of('universaladmin-vault').at) > 50_000, 'two extensions in the same minute')

    const all = await statistics.numbers()
    assert.deepEqual(all.total, { servers: 1, players: 1 }, 'the same server, counted more than once')
    assert.deepEqual(all.plugins.map(({ pluginId, extensionOf, servers, players }) => [pluginId, extensionOf, servers, players]).sort(),
      [['universaladmin', null, 1, 1], ['universaladmin-tab', 'universaladmin', 1, 1], ['universaladmin-vault', 'universaladmin', 1, 1]])
    assert.deepEqual((await statistics.numbers('universaladmin-vault')).total, { servers: 1, players: 1 })
  }, { skip: missing, times: 6 })
})
