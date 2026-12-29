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

  scenario('"on kick" disconnects everybody without access, and keeps the reason among the staff', async () => {
    const admin = await server.join('KickAdmin', { op: true })
    const guest = await server.join('KickedGuest')
    await admin.run('/admin maintenance on kick new world', t('server.result.maintenance-on-kick', 'new world', ANY))
    assert.equal((await guest.kicked()).trim(), 'Back soon, promised')
    assert.ok(admin.online)
    await admin.run('/admin maintenance status', t('commands.maintenance.status-on', 'new world', ANY))
    await admin.run('/admin maintenance off', t('server.result.maintenance-off'))
  })

  scenario('a message of its own, entered in the menu, is shown instead - also after a restart', async () => {
    const admin = await server.join('FormAdmin', { op: true })
    const guest = await server.join('FormGuest')
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
    // "Maintenance: off" on both pages; the form is the question at the same time.
    const switchedOff = new RegExp(`^${t('server.gui.maintenance.switch').pattern}: ${t('gui.off').pattern}$`)
    await menu.open(switchedOff, t('server.gui.maintenance.title'))
    await menu.click(switchedOff)
    const form = await admin.asked(t('server.gui.maintenance.enable'))
    const since = admin.now()
    form.submit({ reason: 'update', message: '§4New <yellow>world, back at 8', kick: true })
    await admin.sees(t('server.result.maintenance-on-kick', 'update', ANY), { since })
    assert.equal((await guest.kicked()).trim(), 'New world, back at 8')
    await server.restart()
    assert.equal((await server.tryJoin('FormGuest')).refused?.trim(), 'New world, back at 8')
    await server.command('admin maintenance off', t('server.result.maintenance-off'))
    await server.join('FormGuest')
  })
})
