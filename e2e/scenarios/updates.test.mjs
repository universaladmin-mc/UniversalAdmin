import { copyFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { after } from 'node:test'
import { extensionJar, OTHER, official } from '../lib/extension.mjs'
import { GitHub } from '../lib/github.mjs'
import { appearsIn, assert, suite, t } from '../lib/harness.mjs'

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
    const plugin = await menu.find(t('update.gui.name', 'E2EExtension'))
    assert.ok(plugin.lore.some(line => appearsIn(t('update.gui.newest', '1.4.0'), line)), String(menu))
    await menu.click(t('update.gui.name', 'E2EExtension'))
    await menu.click(t('gui.confirm'))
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

  scenario('a new UniversalAdmin that an extension does not run with says so', async () => {
    const stops = t('update.list.stops', 'UniversalAdminVault', '1.1.0', '2.0.0')
    await server.command('admin update', stops)

    const admin = await server.join('WarnedAdmin', { op: true })
    await admin.run('/admin update', stops)
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
    await menu.open(t('server.gui.home.updates'), t('update.gui.title'))
    const core = await menu.find(t('update.gui.name', 'UniversalAdmin'))
    assert.ok(core.lore.some(line => appearsIn(t('update.gui.stops', 'UniversalAdminVault', '1.1.0'), line)), String(menu))
  })
})
