import { cpSync, readdirSync, rmSync } from 'node:fs'
import { join } from 'node:path'
import { parse } from 'yaml'
import { release } from '../lib/downloads.mjs'
import { ANY, assert, sleep, suite, t, until } from '../lib/harness.mjs'

/** What the server ran before; its replies are looked at by the parts that never changed. */
const OLD = '1.6.0'

suite('upgrade', { start: false, existing: true }, ({ server, scenario }) => {
  let belongings, migrations

  scenario(`a server on ${OLD} collects some history`, async () => {
    server.configure({ 'moderation.notify-staff': true })
    server.install(await release(OLD))
    await server.start()
    assert.match(server.log.map(entry => entry.text).join('\n'), new RegExp(`UniversalAdmin v${OLD.replaceAll('.', '\\.')}`))
    const admin = await server.join('OldAdmin', { op: true })
    const guest = await server.join('OldGuest')
    const banned = await server.join('OldBanned')
    await server.join('OldFrozen')
    await admin.run('/admin warn OldGuest old warning', /OldGuest/)
    await admin.run('/admin mute OldGuest old mute', /OldGuest/)
    await admin.run('/admin ban OldBanned 30d old ban', /OldBanned/)
    await banned.kicked()
    await admin.run('/admin freeze OldFrozen old freeze', /OldFrozen/)
    await admin.run('/admin notes OldGuest add old note', /OldGuest/)
    await guest.run('/report OldFrozen old report', /OldFrozen/)
    await admin.run('/admin whitelist add OldFriend 30d', /OldFriend/)
    await admin.run('/admin settings set reports.min-reason-length 7', /7/)

    const staff = await server.join('OldStaff', { op: true })
    await server.query('item replace entity OldStaff hotbar.4 with minecraft:diamond_pickaxe[minecraft:damage=100]')
    await server.query('item replace entity OldStaff weapon.offhand with minecraft:torch 12')
    await server.query('xp set OldStaff 20 levels')
    belongings = await server.belongings('OldStaff')
    await staff.run('/staff', /staff mode/i)
    await until(async () => (await server.nbt('OldStaff', 'Inventory')).includes('barrier'), { message: 'the tools' })
    await admin.run('/admin god', /godmode/i)
    await admin.run('/admin vanish', /vanish/i)
    await server.stop()
    // Mistakes in the log of the old version are not what is tested here: 1.6.0 cannot start its
    // statistics and update check on Java 21 (RandomGenerator.getDefault() throws inside Paper).
    server.takeProblems()
    migrations = server.readDatabase(appliedMigrations)
  })

  scenario('the new version starts on it, completes config.yml and keeps what was set', async () => {
    server.install(process.env.E2E_PLUGIN_JAR)
    const comments = server.read('plugins/UniversalAdmin/config.yml').match(/#.*$/gm).length
    await server.start()
    await server.command('admin modules', t('command.modules.header', 16))
    assert.equal(server.config('reports.min-reason-length'), 7)
    assert.equal(server.config('telemetry.enabled'), false)
    assert.ok(server.read('plugins/UniversalAdmin/config.yml').match(/#.*$/gm).length >= comments, 'comments were lost')
  })

  scenario('no staff rank has more permissions than before', async () => {
    assert.equal(server.config('ranks.rights-version'), '2.3')
  })

  scenario('options that are new since then are in config.yml too', async () => {
    assert.equal(server.config('moderation.mute.block-writing'), true)
    assert.ok(server.config('moderation.mute.blocked-commands').includes('msg'))
  })

  scenario('punishments from before are in force and in the history', async () => {
    const mod = await server.join('NewMod', { op: true })
    assert.match((await server.tryJoin('OldBanned')).refused, /old ban/)
    const guest = await server.join('OldGuest')
    await guest.run('hello', t('moderation.enforcement.muted-permanent', 'old mute'))
    await guest.run('/me waves', t('moderation.enforcement.muted-permanent', 'old mute'))
    const since = mod.now()
    await mod.run('/history OldGuest', /old warning/)
    await mod.sees(/old mute/, { since })
    const frozen = await server.join('OldFrozen')
    await frozen.sees(t('moderation.freeze.title'), { since: 0, position: 'title' })
    await mod.run('/unfreeze OldFrozen', t('moderation.result.unfreeze', 'OldFrozen'))
    await mod.run('/unmute OldGuest', t('moderation.result.unmute', 'OldGuest', 1))
    await mod.run('/unban OldBanned', t('moderation.result.unban', 'OldBanned', 1))
    await server.join('OldBanned')
    // Warnings wait for whoever was offline - those of the new version, not all there ever were.
    await sleep(3_500)
    await guest.walk()
    await sleep(1_000)
    assert.ok(!guest.saw(t('moderation.notice.warned', ANY, 'old warning')), 'a warning from before the update was told')
  })

  scenario('notes, reports and the whitelist are still there', async () => {
    const mod = await server.join('NoteMod', { op: true })
    await mod.run('/admin notes OldGuest', /old note/)
    await mod.run('/admin reports open', t('commands.reports.entry', ANY, 'OldFrozen', 'OldGuest', 'old report', ANY))
    await mod.run('/admin whitelist list', /OldFriend/)
    const menu = await mod.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.moderation.name'), t('moderation.gui.home.title'))
    await menu.open(t('moderation.gui.home.recent-count', ANY), t('moderation.gui.list.title.all'))
    assert.ok(menu.texts.some(text => text.includes('OldGuest')), String(menu))
  })

  scenario('who was in staff mode during the upgrade gets everything back', async () => {
    const staff = await server.join('OldStaff')
    await staff.sees(t('moderation.enforcement.staffmode-recovered'), { since: 0 })
    assert.deepEqual(await server.belongings('OldStaff'), belongings)
    assert.equal(await server.nbt('OldStaff', 'Invulnerable'), '0b')
  })

  scenario('vanish and godmode from before are still on, and can be switched off', async () => {
    const guest = await server.join('UpgradeGuest')
    const admin = await server.join('OldAdmin')
    assert.equal(await server.nbt('OldAdmin', 'Invulnerable'), '1b')
    assert.ok(!guest.lists('OldAdmin'))
    // Up to 1.7.1 godmode was only recognised some seconds after joining.
    await admin.sees(new RegExp(t('moderation.toggle.godmode').pattern), { since: 0, position: 'actionbar', timeout: 15_000 })
    await admin.run('/god', t('moderation.result.godmode', t('moderation.gui.status.off')))
    await admin.run('/vanish', t('moderation.result.vanish-off'))
    await until(() => guest.lists('OldAdmin'), { message: 'the player to be visible' })
  })

  scenario('the data from before was copied first, once and complete', async () => {
    const [copy, ...others] = copies()
    assert.ok(copy && !others.length, `copies: ${copies()}`)
    const config = parse(server.read(join(copy, 'config.yml')))
    assert.equal(config.reports['min-reason-length'], 7)
    assert.equal(config.moderation?.mute, undefined, 'the copy has options of the new version')
    server.readDatabase(database => {
      assert.equal(database.prepare('PRAGMA integrity_check').get().integrity_check, 'ok')
      const reasons = database.prepare('SELECT reason FROM punishments').all().map(({ reason }) => reason)
      for (const reason of ['old warning', 'old mute', 'old ban', 'old freeze']) assert.ok(reasons.includes(reason), `${reason}: ${reasons}`)
      assert.deepEqual(appliedMigrations(database), migrations, 'the copy was made after the new version had changed the database')
    }, join(copy, 'data.db'))
    assert.ok(server.readDatabase(appliedMigrations).length > migrations.length, 'the new version changed nothing: this checks nothing')
    await server.restart()
    assert.equal(copies().length, 1, 'a start of the same version made another copy')
  })

  scenario(`going back to ${OLD} with that copy works`, async () => {
    const [copy] = copies()
    await server.stop()
    const data = join(server.folder, 'plugins', 'UniversalAdmin')
    for (const name of readdirSync(data)) if (name !== 'backups') rmSync(join(data, name), { recursive: true })
    cpSync(join(server.folder, copy), data, { recursive: true })
    server.install(await release(OLD))
    await server.start()
    // Lifted by the new version, in force again.
    assert.match((await server.tryJoin('OldBanned')).refused, /old ban/)
    const admin = await server.join('OldAdmin')
    await admin.run('/admin notes OldGuest', /old note/)
    assert.equal(server.config('reports.min-reason-length'), 7)
    await server.stop()
    // Its own mistakes in the log, see above.
    server.takeProblems()
  })

  function appliedMigrations (database) {
    return database.prepare('SELECT version FROM schema_version ORDER BY version').all().map(({ version }) => version)
  }

  function copies () {
    return readdirSync(join(server.folder, 'plugins', 'UniversalAdmin', 'backups'), { withFileTypes: true })
      .filter(entry => entry.isDirectory())
      .map(entry => join('plugins', 'UniversalAdmin', 'backups', entry.name))
  }
})
