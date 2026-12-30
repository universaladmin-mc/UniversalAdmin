import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'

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
    await openPage(admin)
    // The form is the question at the same time.
    await admin.menu.click(switched('off'))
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

  scenario('two who switch it at the same moment: the second one is told, and it stays as the first one left it', async () => {
    const faster = await server.join('FastSwitch', { op: true })
    const slower = await server.join('SlowSwitch', { op: true })
    const off = switched('off')
    await openPage(slower)
    await slower.menu.click(off)
    const form = await slower.asked(t('server.gui.maintenance.enable'))

    await faster.run('/admin maintenance on update', t('server.result.maintenance-on', 'update', ANY))
    await faster.run('/admin maintenance allow FastFriend', t('commands.maintenance.allow-added', 'FastFriend'))
    let since = slower.now()
    form.submit({ reason: 'something else', message: 'Not today' })
    await slower.sees(t('gui.changed-meanwhile', t('server.gui.maintenance.switch'), t('gui.on')), { since })
    await slower.menu.find(switched('on'), item => appearsIn(t('server.gui.maintenance.status-reason', 'update'), item.lore.join(' ')))
    assert.ok(!(await server.tryJoin('SlowGuest')).refused?.includes('Not today'))

    // The page still says "on", but it is off by now: the click does not switch it on again, nor ask whether to.
    await faster.run('/admin maintenance off', t('server.result.maintenance-off'))
    since = slower.now()
    await slower.menu.click(switched('on'))
    await slower.sees(t('gui.changed-meanwhile', t('server.gui.maintenance.switch'), t('gui.off')), { since })
    await slower.menu.find(off)

    // Both at once from the console: neither is lost.
    await server.query('admin maintenance on both')
    server.query('admin maintenance allow FirstFriend')
    await server.query('admin maintenance deny FastFriend')
    await until(async () => {
      const list = await server.query('admin maintenance list')
      return /firstfriend/i.test(list) && !/fastfriend/i.test(list)
    }, { message: 'both changes of the list' })
    await faster.run('/admin maintenance status', t('commands.maintenance.status-on', 'both', ANY))
    await faster.run('/admin maintenance off', t('server.result.maintenance-off'))
  })
})

/** "Maintenance: off" on both pages. */
function switched (state) {
  return new RegExp(`^${t('server.gui.maintenance.switch').pattern}: ${t(`gui.${state}`).pattern}$`)
}

async function openPage (player) {
  await player.open('/admin', t('gui.main-menu.title'))
  await player.menu.open(t('menu.core.server.name'), t('server.gui.home.title'))
  await player.menu.open(switched('off'), t('server.gui.maintenance.title'))
}
