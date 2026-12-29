import { ANY, assert, de, suite, t } from '../lib/harness.mjs'

const CONFIG = 'plugins/UniversalAdmin/config.yml'

/** Answered in the language from before or after, if that is what changed. */
const RELOADED = new RegExp(`${t('command.reload.success', ANY).pattern}|${de('command.reload.success', ANY).pattern}`)

suite('config', ({ server, scenario }) => {
  scenario('/admin reload applies what was edited in the file, and says what needs a restart', async () => {
    const admin = await server.join('ReloadAdmin', { op: true })
    server.configure({ 'general.language': 'de_DE', 'general.per-player-language': false, 'moderation.notify-staff': false })
    await admin.run('/admin reload', RELOADED)
    await admin.run('/checkban ReloadAdmin', de('commands.check.warnings', 0))
    server.configure({ 'general.language': 'en_US', 'moderation.notify-staff': true, 'database.pool-size': 7 })
    const since = admin.now()
    await admin.run('/admin reload', RELOADED)
    await admin.sees(/database\.pool-size/, { since })
    await admin.run('/checkban ReloadAdmin', t('commands.check.warnings', 0))
    server.configure({ 'database.pool-size': 10, 'general.per-player-language': true })
    await admin.run('/admin reload', t('command.reload.success', ANY))
  })

  scenario('a wrong value falls back to the default and is named', async () => {
    server.configure({ 'reports.max-open-per-player': 'many' })
    await server.command('admin reload', t('command.reload.errors', /.*reports\.max-open-per-player.*/))
    server.configure({ 'reports.max-open-per-player': 3 })
    await server.command('admin reload', t('command.reload.success', ANY))
  })

  scenario('a setting changed by command or in the menu is in the file, next to its comments', async () => {
    const admin = await server.join('SettingAdmin', { op: true })
    const comments = server.read(CONFIG).match(/#.*$/gm)
    await admin.run('/admin settings set reports.max-open-per-player 5', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '3', '5'))
    assert.equal(server.config('reports.max-open-per-player'), 5)

    await admin.open('/admin settings', t('settings.gui.home.title'))
    await admin.menu.open(t('settings.topic.reports.name'), t('settings.topic.reports.name'))
    const name = t('settings.entry.reports.notify-sound.name')
    const before = server.config('reports.notify-sound')
    const since = admin.now()
    // "Sound on new reports: on"
    await admin.menu.click(new RegExp(`^${name.pattern}: `))
    await admin.sees(t('settings.changed', t('settings.entry.reports.notify-sound.name'), ANY, ANY), { since })
    assert.equal(server.config('reports.notify-sound'), !before)
    assert.deepEqual(server.read(CONFIG).match(/#.*$/gm), comments)
    await admin.run('/admin settings reset reports.max-open-per-player', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '5', '3'))
  })

  scenario('two on one page of the settings: a click does what its button said, or nothing', async () => {
    const [first, second] = [await server.join('FirstAdmin', { op: true }), await server.join('SecondAdmin', { op: true })]
    const title = t('settings.entry.reports.notify-sound.name')
    const name = new RegExp(`^${title.pattern}: `)
    for (const admin of [first, second]) {
      await admin.open('/admin settings', t('settings.gui.home.title'))
      await admin.menu.open(t('settings.topic.reports.name'), t('settings.topic.reports.name'))
    }
    const before = server.config('reports.notify-sound')
    const since = first.now()
    await first.menu.click(name)
    await first.sees(t('settings.changed', title, ANY, ANY), { since })
    // It still offers what the first one just did.
    const seen = second.now()
    await second.menu.click(name)
    await second.sees(t('gui.changed-meanwhile', title, t(before ? 'gui.off' : 'gui.on')), { since: seen })
    assert.equal(server.config('reports.notify-sound'), !before)
    // The page shows it as it is by now, and the next click changes it.
    await second.menu.click(name)
    await second.sees(t('settings.changed', title, ANY, ANY), { since: seen })
    assert.equal(server.config('reports.notify-sound'), before)
  })

  scenario('an edit nobody reloaded yet survives a change in the game', async () => {
    server.configure({ 'reports.min-reason-length': 9 })
    await server.command('admin settings set reports.max-open-per-player 4', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '3', '4'))
    assert.equal(server.config('reports.min-reason-length'), 9)
    assert.equal(server.config('reports.max-open-per-player'), 4)
    await server.command('admin reload', t('command.reload.success', ANY))
    await server.command('admin settings get reports.min-reason-length', /reports\.min-reason-length = 9/)
    await server.command('admin settings reset reports.max-open-per-player', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '4', '3'))
    await server.command('admin settings reset reports.min-reason-length', t('settings.changed', t('settings.entry.reports.min-reason-length.name'), '9', '3'))
  })

  scenario('a tab in the file: the console names the line, nothing is lost, and reloading works once it is fixed', async () => {
    await server.command('admin settings set reports.max-open-per-player 8', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '3', '8'))
    const good = server.read(CONFIG)
    const lines = good.split('\n')
    const line = lines.findIndex(text => text.startsWith('  max-open-per-player:'))
    assert.ok(line > 0, 'no such line in config.yml')
    lines[line] = '\tmax-open-per-player: 2'
    const broken = lines.join('\n')
    const named = new RegExp(`config\\.yml has a mistake in line ${line + 1}\\b`)

    // While the server runs: the values in use stay.
    server.write(CONFIG, broken)
    server.allowError(named)
    await server.command('admin reload', named)
    await server.command('admin settings get reports.max-open-per-player', /reports\.max-open-per-player = 8/)
    const refused = await server.command('admin settings set reports.max-open-per-player 1', t('settings.action.not-saved', t('settings.entry.reports.max-open-per-player.name'), ANY))
    assert.match(refused, named)
    assert.equal(server.read(CONFIG), broken, 'config.yml was changed')

    // At the start: the settings of the last start, not the defaults.
    const since = server.log.length
    await server.restart()
    const report = await server.logged(named, { since })
    assert.match(report, /config-last-good\.yml/)
    assert.equal(server.read(CONFIG), broken, 'config.yml was changed')
    await server.command('admin settings get reports.max-open-per-player', /reports\.max-open-per-player = 8/)
    await server.command('admin modules', t('command.modules.header', 16))
    const admin = await server.join('BrokenAdmin', { op: true })
    await admin.open('/admin', t('gui.main-menu.title'))

    server.write(CONFIG, good.replace('max-open-per-player: 8', 'max-open-per-player: 6'))
    await admin.run('/admin reload', t('command.reload.success', ANY))
    await server.command('admin settings get reports.max-open-per-player', /reports\.max-open-per-player = 6/)
    await server.command('admin settings reset reports.max-open-per-player', t('settings.changed', t('settings.entry.reports.max-open-per-player.name'), '6', '3'))
  })
})
