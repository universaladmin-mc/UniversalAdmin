import { ANY, appearsIn, assert, suite, t } from '../lib/harness.mjs'

const MODULES = ['players', 'moderation', 'server', 'worlds', 'whitelist', 'performance', 'audit-log', 'ranks', 'settings', 'reports', 'chat', 'nick', 'backups', 'schedule', 'notices', 'alerts']

suite('first-start', { config: null, start: false }, ({ server, scenario }) => {
  // The defaults include statistics and update checks. They get nowhere (see Server#start) and may say so once.
  server.allowError(/Could not send anonymous usage statistics|Could not check/)

  scenario('on an empty folder everything is created and every module runs', async () => {
    assert.ok(!server.exists('plugins/UniversalAdmin'))
    await server.start()
    await assertAllModulesRun()
    assert.equal(server.config('general.language'), 'en_US')
    assert.equal(server.config('modules.moderation'), true)
    assert.equal(server.config('config-version') > 0, true)
    assert.equal(server.config('ranks.rights-version'), '2.6')
    for (const file of ['data.db', 'punishment-templates.yml', 'lang/en_US.yml', 'lang/de_DE.yml']) {
      assert.ok(server.exists(`plugins/UniversalAdmin/${file}`), file)
    }
  })

  scenario('staff are told once where to find the menu, guests are not', async () => {
    let admin = await server.join('Welcomed', { op: true })
    const guest = await server.join('NotStaff')
    await admin.sees(t('gui.welcome.menu'), { since: 0 })
    assert.ok(!guest.saw(t('gui.welcome.menu')))
    admin = await admin.rejoin()
    await server.query('say later')
    await admin.sees('later', { since: 0 })
    assert.ok(!admin.saw(t('gui.welcome.menu')))
  })

  scenario('a second start changes nothing and brings everything back', async () => {
    const config = server.read('plugins/UniversalAdmin/config.yml')
    const since = server.log.length
    await server.restart()
    await assertAllModulesRun()
    assert.equal(server.read('plugins/UniversalAdmin/config.yml'), config)
    const repeated = server.log.slice(since).filter(({ text }) => /Applying (config )?migration|new option\(s\)/.test(text))
    assert.deepEqual(repeated.map(entry => entry.text), [])
  })

  scenario('every command in the help answers in the console', async () => {
    const commands = await helpPages()
    assert.ok(commands.length > 50, `only ${commands.length} commands in the help`)
    for (const command of commands) {
      const since = server.log.length
      const answer = await server.command(`admin ${command}`, /^(?!\[E2EHelper\])/)
      await server.query('')
      const log = server.log.slice(since).map(entry => entry.text).join('\n')
      assert.ok(!appearsIn(t('command.error.internal'), log), `/admin ${command}: ${log}`)
      assert.ok(answer, command)
    }
  })

  async function assertAllModulesRun () {
    const answer = await server.query('admin modules')
    for (const module of MODULES) {
      assert.match(answer, new RegExp(t('command.modules.entry.enabled', ANY, `core:${module}`).pattern), module)
    }
    await server.command('admin status', t('command.status.modules-active', MODULES.length))
  }

  /** The names of all commands the console may use, from every page of /admin help. */
  async function helpPages () {
    const names = []
    for (let page = 1, pages = 1; page <= pages; page++) {
      const text = await server.query(`admin help ${page}`)
      pages = Number(/(\d+)\/(\d+)/.exec(text)[2])
      names.push(...[...text.matchAll(/^\/admin (\S+)/gm)].map(match => match[1]))
    }
    return names
  }
})
