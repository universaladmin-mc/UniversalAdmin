import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

suite('reports', { config: { 'reports.cooldown': '0s' } }, ({ server, scenario }) => {
  scenario('a report reaches the staff who are there and is waiting for those who come later', async () => {
    const helper = await server.join('ReportHelper', { permissions: ['reports.view', 'reports.manage'] })
    const guest = await server.join('Reporter')
    const bystander = await server.join('Griefer')
    const since = { helper: helper.now(), bystander: bystander.now() }
    await guest.run('/report Griefer broke my house', t('reports.filed', 'Griefer'))
    const notice = await helper.sees(t('reports.notify.new', 'Reporter', 'Griefer', 'broke my house', ANY), { since: since.helper })
    assert.ok(!bystander.saw('broke my house', since.bystander), 'the reported player was told')

    const late = await server.join('LateHelper', { permissions: ['reports.view'] })
    await late.sees(t('reports.notify.reminder', 1), { since: 0 })

    const id = /#(\d+)/.exec(notice)[1]
    await helper.run(`/admin reports claim ${id}`, t('reports.claimed', id, 'Griefer'))
    const before = guest.now()
    await helper.run(`/admin reports resolve ${id} rebuilt it`, t('reports.resolved', id, 'Griefer'))
    await guest.sees(t('reports.notify.reporter-resolved', 'Griefer'), { since: before })
    await helper.run(`/admin reports reject ${id}`, t('reports.action.already-closed', id))
    await late.run(`/admin reports resolve ${id}`, t('command.error.no-permission'))
    await helper.run('/admin reports open', t('commands.reports.none-open'))
  })

  scenario('handling a report in the menu: details, claim, note', async () => {
    const helper = await server.join('MenuHelper', { permissions: ['reports.view', 'reports.manage'] })
    const guest = await server.join('MenuReporter')
    const since = helper.now()
    await server.join('MenuGriefer')
    await guest.run('/report MenuGriefer took my sheep', t('reports.filed', 'MenuGriefer'))
    const id = /#(\d+)/.exec(await helper.sees(t('reports.notify.new', 'MenuReporter', 'MenuGriefer', ANY, ANY), { since }))[1]
    const menu = await helper.open('/admin reports', t('reports.gui.list.title'))
    await menu.open(/MenuGriefer/, t('reports.gui.detail.title', id))
    assert.ok(menu.texts.some(text => text.includes('took my sheep')), String(menu))
    await menu.click(t('reports.gui.detail.claim'))
    await until(() => menu.texts.some(text => text.includes('MenuHelper')), { message: () => `the handler on the page. ${menu}` })
    await menu.click(t('reports.gui.detail.resolve'))
    const form = await helper.asked()
    const before = guest.now()
    form.submit({ [form.inputs[0].key]: 'sheep returned' })
    await guest.sees(t('reports.notify.reporter-resolved', 'MenuGriefer'), { since: before })
    await server.command(`admin reports view ${id}`, t('commands.reports.detail', id, 'MenuGriefer', 'MenuReporter', 'took my sheep', ANY, 'MenuHelper'))
  })

  scenario('limits: not oneself, not without a reason, not too many', async () => {
    const guest = await server.join('LimitGuest')
    await server.join('LimitTarget')
    await guest.run('/report LimitGuest I did it', t('reports.action.self'))
    await guest.run('/report LimitTarget no', t('reports.action.reason-too-short', 3))
    for (let i = 1; i <= 3; i++) await guest.run(`/report LimitTarget reason number ${i}`, t('reports.filed', 'LimitTarget'))
    await guest.run('/report LimitTarget one more', t('reports.action.too-many', 3))
  })

  scenario('notes stay among the staff and come up when the player joins', async () => {
    const helper = await server.join('NoteHelper', { permissions: ['moderation.notes'] })
    let guest = await server.join('NoteGuest')
    const reply = await helper.run('/admin notes NoteGuest add was warned about caps', t('moderation.notes.added', 'NoteGuest', ANY))
    const id = /#(\d+)/.exec(reply)[1]
    await helper.run('/admin notes NoteGuest', t('moderation.notes.entry', id, 'was warned about caps', 'NoteHelper', ANY))
    const since = helper.now()
    guest = await guest.rejoin()
    await helper.sees(t('moderation.notes.join-alert', 'NoteGuest', 1), { since })
    assert.ok(!guest.saw('was warned about caps'))
    await guest.run('/admin notes NoteGuest', t('command.error.no-permission'))
    await helper.run(`/admin notes remove ${id}`, t('moderation.notes.removed', id, 'NoteGuest'))
    await helper.run('/admin notes NoteGuest', t('moderation.notes.none', 'NoteGuest'))
  })
})
