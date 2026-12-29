import { rmSync } from 'node:fs'
import { join } from 'node:path'
import { appearsIn, assert, suite, t } from '../lib/harness.mjs'

// Paper 26.4 moved what is in spigot.yml and bukkit.yml into config/paper-global.yml. A server that is updated finds its
// old files put away after the first start, so what we read or name has to be right before and after that.

suite('server-files', { start: false }, ({ server, scenario }) => {
  /** Which of the two places this server has. */
  const placed = (old, moved) => server.exists('spigot.yml') ? [old, 'spigot.yml'] : [moved, 'config/paper-global.yml']

  scenario('BungeeCord mode is known, and the doctor names the file it is in', async () => {
    configure({ bungeecord: true, 'restart-script': './again.sh' })
    await server.start()
    // Everybody could be anybody on a server without account checks - unless they come through a proxy.
    await server.command('admin doctor', new RegExp(`\\[${t('doctor.status.ok').pattern}\\].*${t('doctor.name.login').pattern}`))

    await server.stop()
    server.properties['online-mode'] = true
    await server.start()
    await server.command('admin doctor',
      t('doctor.login.proxy-locked-out', ...placed('settings.bungeecord', 'proxies.bungee-cord.enabled')))
    server.properties['online-mode'] = false
  })

  scenario('the restart form knows the restart script, and where it is set', async () => {
    await server.stop()
    if (server.exists('spigot.yml')) configure({ bungeecord: false, 'restart-script': './again.sh' })
    else {
      server.write('config/paper-global.yml', server.read('config/paper-global.yml')
        .replace(/(\n {2}bungee-cord:\n(?: {4}#.*\n)*) {4}enabled: true\n/, '$1    enabled: false\n'))
    }
    server.write('again.sh', '')
    await server.start()
    const admin = await server.join('ScriptAdmin', { op: true })
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
    assert.ok(await says(t('server.gui.stop.restart-note')))

    rmSync(join(server.folder, 'again.sh'))
    assert.ok(await says(t('server.task.restart.no-script', './again.sh', placed()[1])))

    async function says (expected) {
      await menu.click(t('server.gui.home.restart'))
      const form = await admin.asked(t('server.gui.home.restart'))
      form.cancel()
      await menu.shown(t('server.gui.home.title'))
      return form.body.some(line => appearsIn(expected, line)) || assert.fail(`${expected} is not in ${form.body.join('\n')}`)
    }
  })

  /** Without its version Paper takes a spigot.yml for one of 2013, and switches BungeeCord mode off. */
  function configure (settings) {
    server.write('spigot.yml', `config-version: 12\nsettings:\n  restart-on-crash: false\n${Object.entries(settings)
      .map(([key, value]) => `  ${key}: ${value}\n`).join('')}commands:\n  spam-exclusions: ['']\n`)
  }
})
