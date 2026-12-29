import { ANY, assert, suite, t } from '../lib/harness.mjs'

suite('maintenance', { config: { 'maintenance.kick-message': '§cBack §lsoon§r, <gold>promised' } }, ({ server, scenario }) => {
  scenario('maintenance keeps guests out with its message, and lets staff and allowed players in', async () => {
    const admin = await server.join('MaintAdmin', { op: true })
    const guest = await server.join('MaintGuest')
    await admin.run('/admin maintenance on', t('server.result.maintenance-on', ANY, 0))
    // Without "kick" whoever is there may stay.
    await server.tick()
    assert.ok(guest.online)
    await guest.quit()

    const refused = (await server.tryJoin('MaintGuest')).refused
    assert.equal(refused?.trim(), 'Back soon, promised')
    await server.join('MaintStaff', { permissions: ['bypass.maintenance'] })

    await admin.run('/admin maintenance allow MaintGuest', t('commands.maintenance.allow-added', 'MaintGuest'))
    await server.join('MaintGuest')
    assert.ok((await server.tryJoin('MaintOther')).refused, 'somebody else gets in')
    await admin.run('/admin maintenance deny MaintGuest', t('commands.maintenance.allow-removed', 'MaintGuest'))
    await admin.run('/admin maintenance off', t('server.result.maintenance-off'))
    await server.join('MaintOther')
  })

  scenario('"on kick" disconnects everybody without access, with the reason given', async () => {
    const admin = await server.join('KickAdmin', { op: true })
    const guest = await server.join('KickedGuest')
    // From the console: the game itself refuses "§" in the chat line.
    await server.command('admin maintenance on kick §4New §eworld, back at 8', t('server.result.maintenance-on-kick', ANY, ANY))
    assert.match(await guest.kicked(), /^\s*New world, back at 8\s*$/)
    assert.match((await server.tryJoin('KickedGuest')).refused, /^\s*New world, back at 8\s*$/)
    assert.ok(admin.online)
  })

  scenario('maintenance is still on after a restart, until it is switched off', async () => {
    await server.restart()
    assert.match((await server.tryJoin('KickedGuest')).refused, /New world, back at 8/)
    await server.command('admin maintenance off', t('server.result.maintenance-off'))
    await server.join('KickedGuest')
    await server.command('admin maintenance on', t('server.result.maintenance-on', ANY, ANY))
    // The reason belonged to the time before.
    assert.equal((await server.tryJoin('LaterGuest')).refused?.trim(), 'Back soon, promised')
    await server.command('admin maintenance off', t('server.result.maintenance-off'))
  })
})
