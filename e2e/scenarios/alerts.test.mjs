import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

const name = alert => t(`alerts.kind.${alert}.name`)
/** The name of the switch of an alert while it is on, or off. */
const wanted = (alert, on = true) =>
  new RegExp(`^${t('alerts.gui.kind', name(alert)).pattern}: ${t(on ? 'gui.on' : 'gui.off').pattern}$`)
const report = target => t('reports.notify.new', ANY, target, ANY, ANY)

// Everybody on the staff chooses what they are told.
suite('alerts', { config: { 'reports.cooldown': '0s' } }, ({ server, scenario }) => {
  scenario('switching off the reports is for oneself only, and also counts for the reminder of those that wait', async () => {
    const quiet = await server.join('QuietHelper', { permissions: ['menu.open', 'reports.view'] })
    const other = await server.join('OtherHelper', { permissions: ['menu.open', 'reports.view'] })
    const guest = await server.join('AlertGuest')
    await server.join('AlertGriefer')

    let since = { quiet: quiet.now(), other: other.now() }
    await guest.run('/report AlertGriefer broke my house', t('reports.filed', 'AlertGriefer'))
    await quiet.sees(report('AlertGriefer'), { since: since.quiet })

    await quiet.run('/admin alerts reports off', t('alerts.switched-off', name('reports')))
    since = { quiet: quiet.now(), other: other.now() }
    await guest.run('/report AlertGriefer broke it again', t('reports.filed', 'AlertGriefer'))
    await other.sees(report('AlertGriefer'), { since: since.other })
    await server.tick()
    assert.ok(!quiet.saw(report('AlertGriefer'), since.quiet), 'it was told although it is switched off')

    // Two switches: the reminder is still on.
    let back = await quiet.rejoin()
    await back.sees(t('reports.notify.reminder', ANY), { since: 0 })
    await back.run('/admin alerts open-reports off', t('alerts.switched-off', name('open-reports')))
    back = await back.rejoin()
    await back.run('/admin alerts list', t('alerts.list.unwanted', 'open-reports', name('open-reports')))
    assert.ok(!back.saw(t('reports.notify.reminder', ANY)), 'the reminder came although it is switched off')

    // The lines of the list are switches, too.
    const clicked = back.now()
    await back.clickText(name('reports'))
    await back.sees(t('alerts.switched-on', name('reports')), { since: clicked })
    since = back.now()
    await guest.run('/report AlertGriefer third time', t('reports.filed', 'AlertGriefer'))
    await back.sees(report('AlertGriefer'), { since })
  })

  scenario('the page has a switch for each alert one has the permission for, and it outlasts a restart', async () => {
    const permissions = ['menu.open', 'moderation.notify', 'moderation.warn', 'reports.view']
    let helper = await server.join('PageHelper', { permissions })
    const menu = await helper.open('/admin alerts', t('alerts.gui.title'))
    await menu.find(wanted('reports'))
    assert.ok(!menu.item(t('alerts.gui.kind', name('performance'))), `an alert without its permission. ${menu}`)
    await menu.click(wanted('punishments'))
    await menu.find(wanted('punishments', false))
    await menu.close()
    // Also from the main menu.
    const main = await helper.open('/admin', t('gui.main-menu.title'))
    await main.open(t('menu.core.alerts.name'), t('alerts.gui.title'))
    await main.find(wanted('punishments', false))
    await main.close()
    await helper.quit()
    await server.restart()

    helper = await server.join('PageHelper', { permissions })
    const witness = await server.join('PageWitness', { permissions })
    await server.join('PageGuest')
    const since = { helper: helper.now(), witness: witness.now() }
    await server.command('admin warn PageGuest spam', t('moderation.result.warn', 'PageGuest', 'spam'))
    await witness.sees(t('moderation.notify.warn', ANY, 'PageGuest', 'spam'), { since: since.witness })
    await server.tick()
    assert.ok(!helper.saw(t('moderation.notify.warn', ANY, 'PageGuest', 'spam'), since.helper), 'it was told after the restart')

    const again = await helper.open('/admin alerts', t('alerts.gui.title'))
    await again.click(wanted('punishments', false))
    await until(() => again.item(wanted('punishments')), { message: () => `the switch to be on again. ${again}` })
  })

  scenario('nobody reaches an alert they may not get, and players do not have the command', async () => {
    const helper = await server.join('SmallHelper', { permissions: ['menu.open', 'reports.view'] })
    await helper.run('/admin alerts performance off', t('alerts.unknown', 'performance'))
    const guest = await server.join('SmallGuest')
    await guest.run('/admin alerts', t('error.no-permission'))
    await server.command('admin alerts list', t('command.error.player-only'))
    const without = await server.join('MenuOnly', { permissions: ['menu.open'] })
    await without.run('/admin alerts list', t('alerts.none'))
    await (await without.open('/admin alerts', t('alerts.gui.title'))).find(t('alerts.gui.empty'))
  })
})
