import { ANY, assert, equals, sleep, suite, t, until } from '../lib/harness.mjs'

const MOTD = 'The usual text'
const RELOADED = t('command.reload.success', ANY)

suite('server-list', { properties: { motd: MOTD, 'pause-when-empty-seconds': 2 } }, ({ server, scenario }) => {
  scenario('vanished players are neither counted nor named, also right after they leave', async () => {
    const ghost = await server.join('ListGhost', { op: true })
    const guest = await server.join('ListGuest')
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

    // Empty, the server is paused with the names it has drawn up last.
    await guest.quit()
    await names('ListGhost')
    await back.run('/vanish', t('moderation.result.vanish-on'))
    await back.quit()
    await sleep(12_000)
    const empty = await server.ping()
    assert.ok(empty.online === 0 && empty.names.length === 0, JSON.stringify(empty))
  })

  scenario('maintenance shows with the title of its screen until it is over, also after a restart', async () => {
    await usual()
    await server.command('admin maintenance on a secret reason', t('server.result.maintenance-on', 'a secret reason', 0))
    await maintenance(t('server.server-list.line-1'), t('server.server-list.line-2'))
    await server.join('ListStaff', { permissions: ['bypass.maintenance'] })

    server.configure({ 'maintenance.kick-message': '<gold><bold>New world</bold></gold>\n\nBack <aqua>at 8</aqua>\nMore below' })
    await server.command('admin reload', RELOADED)
    await maintenance('New world', 'Back at 8')

    // With these the game would refuse the whole answer.
    server.configure({ 'maintenance.kick-message': '<click:open_file:/a><hover:show_item:no_item:1><head:NameOfNobodyAtAll>New world' })
    await server.command('admin reload', RELOADED)
    await maintenance('New world', t('server.server-list.line-2'))
    server.configure({ 'maintenance.kick-message': 'x'.repeat(33_000) })
    await server.command('admin reload', RELOADED)
    await maintenance('x'.repeat(150), t('server.server-list.line-2'))

    server.configure({ 'maintenance.kick-message': '<gold><bold>New world</bold></gold>\n\nBack <aqua>at 8</aqua>\nMore below' })
    await server.command('admin reload', RELOADED)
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
    assert.ok(equals(line1, lines[0]), `${line1} is not the first line: ${lines[0]}`)
    assert.ok(equals(line2, lines[1]), `${line2} is not the second line: ${lines[1]}`)
    assert.ok(equals(t('server.server-list.instead-of-player-count'), instead ?? ''), `instead of the player count: ${instead}`)
  }
})
