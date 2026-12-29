import { ANY, assert, suite, t } from '../lib/harness.mjs'

suite('chat', ({ server, scenario }) => {
  scenario('staff chat is for staff only: by command, by prefix and as a mode', async () => {
    const sender = await server.join('ChatStaff', { permissions: ['chat.staff'] })
    const other = await server.join('ChatStaff2', { permissions: ['chat.staff'] })
    const guest = await server.join('ChatGuest')
    const heard = async (text, say) => {
      const since = { other: other.now(), guest: guest.now() }
      sender.say(say)
      await other.sees(t('chat.staff.format', 'ChatStaff', text), { since: since.other })
      await server.logged(new RegExp(text), { since: 0 })
      await quiet(guest, text, since.guest)
    }
    await heard('secret one', '/sc secret one')
    await heard('secret two', '#secret two')
    await sender.run('/sc', t('chat.staff.toggled', ANY))
    await heard('secret three', 'secret three')
    await sender.run('/sc', t('chat.staff.toggled', ANY))
    const since = guest.now()
    sender.say('hello everybody')
    await guest.sees('hello everybody', { since })
    // For guests the prefix is a normal message, and the command does not exist.
    const later = sender.now()
    guest.say('#1 in the ranking')
    await sender.sees('#1 in the ranking', { since: later })
    const now = other.now()
    guest.say('/sc let me in')
    await quiet(other, 'let me in', now)
  })

  scenario('a locked chat is for staff only, also with /me', async () => {
    const admin = await server.join('LockAdmin', { op: true })
    const guest = await server.join('LockGuest')
    await admin.run('/admin chat lock', t('chat.locked-broadcast', 'LockAdmin'))
    let since = admin.now()
    await guest.run('hello in there', t('chat.locked-blocked'))
    await guest.run('/me waves', t('chat.locked-blocked'))
    await quiet(admin, 'hello in there', since)
    await quiet(admin, 'waves', since)
    since = guest.now()
    admin.say('staff may talk')
    await guest.sees('staff may talk', { since })
    await admin.run('/admin chat unlock', t('chat.unlocked-broadcast', 'LockAdmin'))
    since = admin.now()
    guest.say('hello again')
    await admin.sees('hello again', { since })
  })

  scenario('slow mode makes players wait, also after rejoining', async () => {
    const admin = await server.join('SlowAdmin', { op: true })
    let guest = await server.join('SlowGuest')
    await admin.run('/admin chat slow 30s', t('chat.slowmode-broadcast', ANY, 'SlowAdmin'))
    let since = admin.now()
    guest.say('first message')
    await admin.sees('first message', { since })
    await guest.run('second message', t('chat.slowmode-blocked', ANY))
    guest = await guest.rejoin()
    await guest.run('third message', t('chat.slowmode-blocked', ANY))
    await quiet(admin, 'third message', since)
    since = admin.now()
    admin.say('one')
    admin.say('two')
    await admin.sees('two', { since })
    await admin.run('/admin chat slow off', t('chat.slowmode-off-broadcast', 'SlowAdmin'))
    guest.say('fourth message')
    await admin.sees('fourth message', { since })
  })

  scenario('clearing the chat pushes everything out of view for guests, not for staff', async () => {
    const admin = await server.join('ClearAdmin', { op: true })
    const guest = await server.join('ClearGuest')
    const since = { admin: admin.now(), guest: guest.now() }
    await admin.run('/admin chat clear', t('chat.clear-done', 1))
    await guest.sees(t('chat.cleared-broadcast', 'ClearAdmin'), { since: since.guest })
    const blank = player => player.messages.slice(since[player === admin ? 'admin' : 'guest']).filter(({ text }) => !text.trim()).length
    assert.equal(blank(guest), 100)
    assert.equal(blank(admin), 0)
  })

  /** What was sent before this has arrived when the server's next message has. */
  async function quiet (player, text, since) {
    await server.query('say all quiet')
    await player.sees('all quiet', { since })
    assert.ok(!player.saw(text, since), `${player.name} saw "${text}"`)
  }
})
