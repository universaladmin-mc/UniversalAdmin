import { ANY, assert, equals, sleep, suite, t, until } from '../lib/harness.mjs'

const MOTD = 'The usual text'
const RELOADED = t('command.reload.success', ANY)

suite('server-list', { properties: { motd: MOTD } }, ({ server, scenario }) => {
  scenario('vanished players are neither counted nor named, also right after they leave', async () => {
    const ghost = await server.join('ListGhost', { op: true })
    await server.join('ListGuest')
    await names('ListGhost', 'ListGuest')
    assert.equal((await server.ping()).online, 2)

    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    const hidden = await server.ping()
    assert.equal(hidden.online, 1)
    assert.deepEqual(hidden.names, ['ListGuest'])

    // The server draws up its names every five seconds: these are still the ones with the vanished player.
    await ghost.quit()
    for (let second = 0; second < 7; second++) {
      const answer = await server.ping()
      assert.ok(answer.online === 1 && !answer.names.includes('ListGhost'), JSON.stringify(answer))
      await sleep(1_000)
    }

    const back = await server.join('ListGhost')
    assert.equal((await server.ping()).online, 1, 'who comes back vanished is counted')
    await back.run('/vanish', t('moderation.result.vanish-off'))
    assert.equal((await server.ping()).online, 2)
    await names('ListGhost', 'ListGuest')
  })

  scenario('maintenance shows with the title of its screen until it is over, also after a restart', async () => {
    await usual()
    await server.command('admin maintenance on a secret reason', t('server.result.maintenance-on', 'a secret reason', 0))
    // Without a text of the owner: ours, with both of its lines.
    const { text } = await server.ping()
    assert.ok(text.split('\n').length === 2 && equals(t('server.maintenance.at-the-door'), text.replace('\n', '')), text)
    await server.join('ListStaff', { permissions: ['bypass.maintenance'] })

    server.configure({ 'maintenance.kick-message': 'Only one line' })
    await server.command('admin reload', RELOADED)
    await maintenance('Only one line', t('server.server-list.line-2'))
    server.configure({ 'maintenance.kick-message': '<gold><bold>New world</bold></gold>\n\nBack <aqua>at 8</aqua>\nMore below' })
    await server.command('admin reload', RELOADED)
    await maintenance('New world', 'Back at 8')
    await server.restart()
    await maintenance('New world', 'Back at 8')

    await server.command('admin maintenance off', t('server.result.maintenance-off'))
    await usual()
  })

  scenario('the setting leaves the usual entry alone, and so does a server behind a proxy', async () => {
    server.configure({ 'maintenance.show-in-server-list': false })
    await server.command('admin reload', RELOADED)
    await server.command('admin maintenance on', t('server.result.maintenance-on', ANY, 0))
    await usual()
    server.configure({ 'maintenance.show-in-server-list': true })
    await server.command('admin reload', RELOADED)
    await maintenance('New world', 'Back at 8')

    await server.stop()
    server.write('config/paper-global.yml', server.read('config/paper-global.yml')
      .replace(/(\n {2}velocity:\n)(?: {4}.*\n)+/, "$1    enabled: true\n    online-mode: false\n    secret: 'e2e'\n"))
    await server.start()
    await server.command('admin maintenance status', t('commands.maintenance.status-on', ANY, 0))
    await usual()
  })

  /** Waits for the server to draw up its names, which it does every five seconds. */
  async function names (...expected) {
    await until(async () => (await server.ping()).names.join() === expected.join(), { message: `${expected.join(', ')} in the server list` })
  }

  async function usual () {
    const { text, instead } = await server.ping()
    assert.deepEqual({ text, instead }, { text: MOTD, instead: null })
  }

  async function maintenance (line1, line2) {
    const { text, instead } = await server.ping()
    const lines = text.split('\n')
    assert.equal(lines.length, 2, text)
    assert.equal(lines[0], line1)
    assert.ok(equals(line2, lines[1]), `${line2} is not the second line: ${lines[1]}`)
    assert.ok(equals(t('server.server-list.instead-of-player-count'), instead ?? ''), `instead of the player count: ${instead}`)
  }
})
