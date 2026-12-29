import { copyFileSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { after } from 'node:test'
import { extensionJar, OTHER, official } from '../lib/extension.mjs'
import { GitHub } from '../lib/github.mjs'
import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'

const github = new GitHub()
const VAULT = official('vault', 'UniversalAdminVault')
/** What runs, and the major version after it. */
const core = process.env.E2E_PLUGIN_VERSION
const newCore = `${Number(core.split('.')[0]) + 1}.0.0`

/** The buttons of the list start with the space that keeps them apart. */
const button = key => {
  const text = t(key)
  text.pattern = text.pattern.trimStart()
  return text
}

suite('updates', { start: false, config: { 'update.check-for-updates': true } }, ({ server, scenario }) => {
  after(() => github.stop())

  const available = (name, installed, newest) => t('update.list.available', name, installed, newest)
  const install = (extension, version, options) =>
    copyFileSync(extensionJar(extension, version, options), join(server.folder, 'plugins', `${extension.name}.jar`))
  /** What the next restart will install. */
  const staged = () => server.exists('plugins/update') ? readdirSync(join(server.folder, 'plugins', 'update')).sort() : []

  /** The newest entry of an action in the audit log. @param {string} about has to be in its summary */
  const audited = (action, about = '') => until(() => server.readDatabase(database => database.prepare(
    'SELECT * FROM audit_log WHERE event_type = ? AND summary LIKE ? ORDER BY id DESC LIMIT 1').get(action, `%${about}%`)),
  { message: `an audit entry of ${action} ${about}` })

  scenario('/admin update shows what is new and installs nothing', async () => {
    await github.start()
    server.flags = github.flags
    install(OTHER, '1.0.0')
    github.releaseCore(newCore)
    github.releaseExtension('1.1.0')
    await server.start()

    const since = server.log.length
    const line = await server.command('admin update', available('UniversalAdmin', core, newCore))
    assert.ok(appearsIn(t('update.list.major'), line), line)
    await server.logged(available('E2EExtension', '1.0.0', '1.1.0'), { since })
    await server.logged(t('update.console.notes', `https://github.com/e2e/e2e-extension/releases/tag/v1.1.0`), { since })
    await server.logged(t('update.console.all'), { since })
    assert.deepEqual(github.downloads, [])
    assert.deepEqual(staged(), [])
  })

  scenario('who joins hears about it once, and installs a single plugin with two clicks', async () => {
    const admin = await server.join('UpdateAdmin', { op: true })
    await admin.sees(t('update.notice.available', `E2EExtension 1.1.0, UniversalAdmin ${newCore}`), { since: 0 })
    await admin.clickText(button('update.notice.open'))
    await admin.sees(available('E2EExtension', '1.0.0', '1.1.0'))
    await admin.clickText(button('update.button.only'))
    await admin.sees(t('update.result.applied', 'E2EExtension', '1.1.0'))
    await admin.sees(button('update.button.restart'), { since: 0 })
    assert.deepEqual(github.downloads, ['e2e-extension-1.1.0.jar'])
    assert.deepEqual(staged(), ['E2EExtension.jar'])

    github.releaseExtension('1.2.0')
    await server.restart()
    await server.command('admin update', available('E2EExtension', '1.1.0', '1.2.0'))
  })

  scenario('another release by the time of the confirmation is shown instead of installed', async () => {
    github.releaseExtension('1.3.0', { needs: newCore })
    const downloads = github.downloads.length
    const since = server.log.length
    await server.command('admin update confirm', t('update.confirm.changed', 'E2EExtension', '1.3.0'))
    const line = await server.logged(available('E2EExtension', '1.1.0', '1.3.0'), { since })
    assert.ok(appearsIn(t('update.list.with-core'), line), line)
    assert.equal(github.downloads.length, downloads)
    assert.deepEqual(staged(), [])
  })

  scenario('an extension brings the UniversalAdmin it needs along, and both run after the restart', async () => {
    const since = server.log.length
    await server.command('admin update confirm E2EExtension', t('update.result.applied', 'E2EExtension', '1.3.0'), { timeout: 30_000 })
    await server.logged(t('update.result.applied', 'UniversalAdmin', newCore), { since })
    assert.deepEqual(staged(), ['E2EExtension.jar', 'UniversalAdmin.jar'])

    github.releaseExtension('1.4.0', { broken: true })
    await server.restart()
    await server.command('admin update', t('update.list.current', 'UniversalAdmin', newCore))
    assert.deepEqual(staged(), [])
  })

  scenario('the menu installs, too, and says why it could not', async () => {
    const admin = await server.join('MenuAdmin', { op: true })
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
    await menu.open(t('server.gui.home.updates'), t('update.gui.title'))
    const since = admin.now()
    await menu.click(t('update.gui.name-available', 'E2EExtension', '1.3.0', '1.4.0'))
    await admin.sees('releases/tag/v1.4.0', { since })
    await menu.click(t('update.gui.install', 'E2EExtension'))
    await admin.sees(t('update.result.failed', 'E2EExtension', '1.4.0', t('update.problem.wrong-checksum', 'e2e-extension-1.4.0.jar')))
    assert.deepEqual(staged(), [])
  })

  scenario('an official extension that switched itself off can be updated, one that is only called the same is left alone', async () => {
    await server.stop()
    install(VAULT, '1.0.0', { off: true })
    install({ ...OTHER, name: 'UniversalAdminTAB' }, '1.0.0', { off: true })
    github.releaseExtension('1.1.0', { of: VAULT })
    github.releaseExtension('1.1.0', { of: official('tab', 'UniversalAdminTAB') })
    await server.start()

    const since = server.log.length
    const line = await server.command('admin update', available('UniversalAdminVault', '1.0.0', '1.1.0'))
    assert.ok(appearsIn(t('update.list.switched-off'), line), line)
    await server.logged(t('update.console.all'), { since })
    assert.ok(!server.log.slice(since).some(({ text }) => text.includes('UniversalAdminTAB')), 'somebody else\'s plugin is in the list')
    await server.command('admin update confirm UniversalAdminVault', t('update.result.applied', 'UniversalAdminVault', '1.1.0'))
    assert.deepEqual(staged(), ['UniversalAdminVault.jar'])

    github.releaseCore('99.0.0', ['needs-universaladmin-vault-2.0.0.txt'])
    const restart = server.log.length
    await server.restart()
    await server.logged(/\[UniversalAdminVault\] Version 1\.1\.0 runs\./, { since: restart })
  })

  scenario('another file under the same version is not installed without being shown first', async () => {
    github.releaseExtension('1.2.0', { of: VAULT })
    // The answer of a minute ago is remembered for the list.
    await server.restart()
    await server.command('admin update', available('UniversalAdminVault', '1.1.0', '1.2.0'))
    github.releaseExtension('1.2.0', { of: VAULT })
    await server.command('admin update confirm UniversalAdminVault', t('update.confirm.exchanged', 'UniversalAdminVault', '1.2.0'))
    assert.deepEqual(staged(), [])
  })

  scenario('what a download left behind is not installed, and a second jar stops an update', async () => {
    await server.stop()
    const waiting = join(server.folder, 'plugins', 'update')
    const jar = extensionJar(VAULT, '1.9.0')
    mkdirSync(join(waiting, 'universaladmin-download'), { recursive: true })
    copyFileSync(jar, join(waiting, 'universaladmin-download', 'UniversalAdminVault.jar'))
    server.write('plugins/update/update-1234567890.jar.tmp', readFileSync(jar).subarray(0, 500))
    await server.start()
    await server.command('admin update', available('UniversalAdminVault', '1.1.0', '1.2.0'))
    assert.deepEqual(staged(), [])

    copyFileSync(jar, join(waiting, 'by-hand.jar'))
    await server.command('admin update confirm UniversalAdminVault',
      t('update.result.failed', 'UniversalAdminVault', '1.2.0', t('update.problem.second-jar', join('plugins', 'update', 'by-hand.jar'))))
    assert.deepEqual(staged(), ['by-hand.jar'])
    const entry = await audited('core:update.apply')
    assert.ok(entry.reason?.startsWith('UniversalAdminVault 1.2.0: ') && entry.reason.includes('by-hand.jar'), JSON.stringify(entry))
    rmSync(join(waiting, 'by-hand.jar'))
  })

  scenario('a jar put there by hand is left alone, and a deleted download can be repeated', async () => {
    const waiting = join(server.folder, 'plugins', 'update', 'UniversalAdminVault.jar')
    const byHand = readFileSync(extensionJar(VAULT, '1.9.0'))
    writeFileSync(waiting, byHand)
    await server.command('admin update', available('UniversalAdminVault', '1.1.0', '1.2.0'))
    await server.command('admin update confirm UniversalAdminVault', t('update.result.failed', 'UniversalAdminVault', '1.2.0',
      t('update.problem.already-there', join('plugins', 'update', 'UniversalAdminVault.jar'))))
    assert.deepEqual(readFileSync(waiting), byHand)

    rmSync(waiting)
    for (let time = 0; time < 2; time++) {
      await server.command('admin update confirm UniversalAdminVault', t('update.result.applied', 'UniversalAdminVault', '1.2.0'))
      await server.command('admin update', t('update.list.waiting', 'UniversalAdminVault', '1.1.0', '1.2.0'))
      rmSync(waiting)
      await server.command('admin update', available('UniversalAdminVault', '1.1.0', '1.2.0'))
    }
  })

  scenario('without an update folder the jar that runs is not overwritten', async () => {
    await server.stop()
    // Paper 26.4 has moved it.
    const [setting, file] = server.exists('bukkit.yml') ? ['settings.update-folder', 'bukkit.yml']
      : ['misc.update-folder', 'config/paper-global.yml']
    const settings = server.read(file)
    server.write(file, /^ *update-folder:/m.test(settings) ? settings.replace(/^( *update-folder:).*$/m, "$1 ''")
      : settings.replace(/^settings:$/m, "settings:\n  update-folder: ''"))
    const running = readFileSync(join(server.folder, 'plugins', 'UniversalAdminVault.jar'))
    await server.start()
    await server.command('admin update', available('UniversalAdminVault', '1.1.0', '1.2.0'))
    await server.command('admin update confirm UniversalAdminVault',
      t('update.result.failed', 'UniversalAdminVault', '1.2.0', t('update.problem.no-update-folder', setting, file)))
    assert.deepEqual(readFileSync(join(server.folder, 'plugins', 'UniversalAdminVault.jar')), running)
    await server.stop()
    server.write(file, settings)
    await server.start()
  })

  scenario('a new UniversalAdmin that an extension does not run with says so', async () => {
    const stops = t('update.list.stops', 'UniversalAdminVault', '1.1.0', '2.0.0')
    await server.command('admin update', stops)

    const admin = await server.join('WarnedAdmin', { op: true })
    await admin.run('/admin update', stops)
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
    await menu.open(t('server.gui.home.updates'), t('update.gui.title'))
    const core = await menu.find(t('update.gui.name-available', 'UniversalAdmin', ANY, ANY))
    assert.ok(core.lore.some(line => appearsIn(t('update.gui.stops', 'UniversalAdminVault', '1.1.0'), line)), String(menu))
  })

  scenario('an automatic download is in the audit log', async () => {
    await server.stop()
    server.configure({ 'update.auto-download': true })
    github.releaseExtension('1.4.1')
    const since = server.log.length
    await server.start()
    // The first check comes two to three minutes after the start.
    await server.logged('E2EExtension 1.4.1 was downloaded to', { since, timeout: 200_000 })
    const entry = await audited('core:update.download', 'E2EExtension 1.4.1')
    assert.deepEqual([entry.actor_type, entry.actor_name, entry.old_value, entry.new_value], ['SYSTEM', 'UniversalAdmin', '1.3.0', '1.4.1'])
    // The one of UniversalAdmin waits for a decision, because it stops Vault.
    await server.logged('UniversalAdminVault 1.2.0 was downloaded to', { since })
    assert.deepEqual(staged(), ['E2EExtension.jar', 'UniversalAdminVault.jar'])
    await server.command('admin update', t('update.list.waiting', 'E2EExtension', '1.3.0', '1.4.1'))
  }, { times: 2 })
})
