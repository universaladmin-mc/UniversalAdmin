import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'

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
    await guest.sees(t('reports.notify.reporter-resolved', 'broke my house'), { since: before })
    await helper.run(`/admin reports reject ${id}`, t('reports.action.already-closed', id))
    await late.run(`/admin reports resolve ${id}`, t('error.no-permission'))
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
    await guest.sees(t('reports.notify.reporter-resolved', 'took my sheep'), { since: before })
    await server.command(`admin reports view ${id}`, t('commands.reports.detail', id, 'MenuGriefer', 'MenuReporter', 'took my sheep', ANY, 'MenuHelper'))
  })

  scenario('the page of a report keeps its buttons where they are, and closing it leads to the next one', async () => {
    const helper = await server.join('PlaceHelper', { permissions: ['reports.view', 'reports.manage'] })
    const guest = await server.join('PlaceReporter')
    const ids = []
    for (const name of ['PlaceFirst', 'PlaceSecond']) {
      const griefer = await server.join(name)
      const since = helper.now()
      await guest.run(`/report ${name} griefing`, t('reports.filed', name))
      ids.push(/#(\d+)/.exec(await helper.sees(t('reports.notify.new', 'PlaceReporter', name, ANY, ANY), { since }))[1])
      if (name === 'PlaceSecond') await griefer.quit()
    }
    const [first, second] = ids
    const menu = await helper.open('/admin reports', t('reports.gui.list.title'))
    await menu.open(/PlaceFirst/, t('reports.gui.detail.title', first))
    const slot = key => menu.items.find(item => appearsIn(t(key), item.name))?.slot
    const places = { resolve: slot('reports.gui.detail.resolve'), reject: slot('reports.gui.detail.reject'), claim: slot('reports.gui.detail.claim') }

    await menu.click(t('reports.gui.detail.claim'))
    assert.equal((await menu.find(t('reports.gui.detail.release'))).slot, places.claim)
    assert.equal(slot('reports.gui.detail.resolve'), places.resolve)

    const before = helper.now()
    await menu.click(t('reports.gui.detail.reject'))
    ;(await helper.asked()).submit()
    await helper.sees(t('reports.rejected', first, 'PlaceFirst'), { since: before })
    await menu.shown(t('reports.gui.detail.title', second))
    assert.equal(slot('reports.gui.detail.resolve'), places.resolve)
    assert.equal(slot('reports.gui.detail.reject'), places.reject)

    // None is left: back to the list. A closed one still has its buttons, grey.
    await menu.click(t('reports.gui.detail.resolve'))
    ;(await helper.asked()).submit()
    await menu.shown(t('reports.gui.list.title'))
    await helper.open(`/admin reports view ${second}`, t('reports.gui.detail.title', second))
    const resolve = await menu.find(t('reports.gui.detail.resolve'))
    assert.equal(resolve.slot, places.resolve)
    assert.ok(appearsIn(t('reports.gui.detail.closed'), resolve.lore.join(' ')), resolve.lore.join(' | '))
  })

  scenario('two who close the same report: the second one sees how it ended', async () => {
    const permissions = ['reports.view', 'reports.manage']
    const faster = await server.join('FasterHelper', { permissions })
    const slower = await server.join('SlowerHelper', { permissions })
    const guest = await server.join('TwiceReporter')
    await server.join('TwiceReported')
    const since = faster.now()
    await guest.run('/report TwiceReported griefing', t('reports.filed', 'TwiceReported'))
    const id = /#(\d+)/.exec(await faster.sees(t('reports.notify.new', 'TwiceReporter', 'TwiceReported', ANY, ANY), { since }))[1]
    const page = t('reports.gui.detail.title', id)
    for (const helper of [faster, slower]) await helper.open(`/admin reports view ${id}`, page)

    // By command there is no page to go back to - and after a form no menu either, unless it opens again.
    await slower.menu.click(t('reports.gui.detail.reject'))
    const answer = await slower.asked()
    await faster.menu.click(t('reports.gui.detail.resolve'))
    ;(await faster.asked()).submit()
    await faster.sees(t('reports.resolved', id, 'TwiceReported'), { since })
    answer.submit()
    await slower.sees(t('reports.action.already-closed', id), { since })
    for (const helper of [faster, slower]) {
      await helper.menu.find(t('reports.gui.detail.resolve'), item => appearsIn(t('reports.gui.detail.closed'), item.lore.join(' ')))
    }
  })

  scenario('a report about oneself has to be handled by somebody else', async () => {
    const accused = await server.join('AccusedMod', { permissions: ['reports.view', 'reports.manage'] })
    const helper = await server.join('OtherMod', { permissions: ['reports.view', 'reports.manage'] })
    const guest = await server.join('AccusingGuest')
    const since = helper.now()
    await guest.run('/report AccusedMod is unfair', t('reports.filed', 'AccusedMod'))
    const id = /#(\d+)/.exec(await helper.sees(t('reports.notify.new', 'AccusingGuest', 'AccusedMod', ANY, ANY), { since }))[1]

    const refused = t('reports.action.about-yourself')
    for (const command of ['claim', 'resolve', 'reject']) await accused.run(`/admin reports ${command} ${id}`, refused)
    const menu = await accused.open(`/admin reports view ${id}`, t('reports.gui.detail.title', id))
    const reject = await menu.find(t('reports.gui.detail.reject'))
    assert.ok(appearsIn(refused, reject.lore.join(' ')), reject.lore.join(' | '))
    await menu.click(t('reports.gui.detail.reject'))
    await server.tick()
    assert.ok(!accused.form, 'a form opened')

    await helper.run(`/admin reports assign ${id} AccusedMod`, t('reports.action.about-receiver', 'AccusedMod'))

    // Nor do they read what the others write about it, or write something themselves.
    const others = await helper.open(`/admin reports view ${id}`, t('reports.gui.detail.title', id))
    await others.click(t('reports.gui.comments.write'))
    const form = await helper.asked()
    form.submit({ [form.inputs[0].key]: 'the guest is right' })
    await others.find(t('reports.gui.detail.comments', 1))
    await accused.open(`/admin reports view ${id}`, t('reports.gui.detail.title', id))
    const comments = await menu.find(t('reports.gui.detail.comments-of-others'))
    assert.ok(appearsIn(t('reports.gui.detail.comments-about-you'), comments.lore.join(' ')), comments.lore.join(' | '))
    assert.ok(!menu.texts.some(text => text.includes('the guest is right')), String(menu))
    await helper.run(`/admin reports reject ${id}`, t('reports.rejected', id, 'AccusedMod'))
  })

  scenario('a report changes hands: given, commented on, put back', async () => {
    const giver = await server.join('GivingMod', { permissions: ['reports.view', 'reports.manage'] })
    const receiver = await server.join('ReceivingMod', { permissions: ['reports.view', 'reports.manage'] })
    const guest = await server.join('HandGuest')
    await server.join('HandGriefer')
    const since = giver.now()
    await guest.run('/report HandGriefer stole a horse', t('reports.filed', 'HandGriefer'))
    const id = /#(\d+)/.exec(await giver.sees(t('reports.notify.new', 'HandGuest', 'HandGriefer', ANY, ANY), { since }))[1]

    const menu = await giver.open(`/admin reports view ${id}`, t('reports.gui.detail.title', id))
    await menu.click(t('reports.gui.comments.write'))
    let form = await giver.asked()
    form.submit({ [form.inputs[0].key]: 'the horse is in the desert' })
    await giver.sees(t('reports.commented', id), { since })
    await menu.find(t('reports.gui.detail.comments', 1))
    const before = receiver.now()
    await menu.open(t('reports.gui.detail.give'), t('reports.gui.detail.give-title', id))
    await menu.click(/ReceivingMod/)
    await giver.sees(t('reports.assigned', id, 'HandGriefer', 'ReceivingMod'), { since })
    await receiver.sees(t('reports.notify.given', id, 'HandGriefer', 'GivingMod'), { since: before })

    await giver.run(`/admin reports release ${id}`, t('reports.action.not-yours', id))
    await server.command(`admin reports view ${id}`, t('commands.reports.comment', 'GivingMod', ANY, 'the horse is in the desert'))
    await receiver.run(`/admin reports release ${id}`, t('reports.released', id, 'HandGriefer'))
    await giver.run(`/admin reports reject ${id}`, t('reports.rejected', id, 'HandGriefer'))
  })

  scenario('limits: not oneself, not without a reason, not too many', async () => {
    const guest = await server.join('LimitGuest')
    await server.join('LimitTarget')
    await guest.run('/report LimitGuest I did it', t('command.error.self-target'))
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
    await guest.run('/admin notes NoteGuest', t('error.no-permission'))
    await helper.run(`/admin notes remove ${id}`, t('moderation.notes.removed', id, 'NoteGuest'))
    await helper.run('/admin notes NoteGuest', t('moderation.notes.none', 'NoteGuest'))
  })

  scenario('nobody finds out whether there are notes about them, except whoever nobody is above', async () => {
    let noted = await server.join('NotedMod', { permissions: ['moderation.notes', 'players.view'] })
    const helper = await server.join('NoteHelper', { permissions: ['moderation.notes', 'players.view'] })
    const aboutThem = '/admin notes NotedMod'
    const refused = t('moderation.notes.about-yourself')

    // The same answer before there is one ...
    await noted.run(aboutThem, refused)
    const reply = await helper.run(`${aboutThem} add gives items to friends`, t('moderation.notes.added', 'NotedMod', ANY))
    const id = /#(\d+)/.exec(reply)[1]
    const start = noted.now()
    await noted.run(aboutThem, refused, { since: start })
    await noted.run(`${aboutThem} add is always nice`, refused)
    await noted.run(`/admin notes remove ${id}`, t('moderation.notes.not-found', id))

    // ... and on the profile.
    await noted.open('/admin player NotedMod', 'NotedMod')
    const button = await noted.menu.find(t('moderation.notes.gui.button'))
    assert.ok(appearsIn(refused, button.lore.join(' ')), button.lore.join(' | '))
    await helper.open('/admin player NotedMod', 'NotedMod')
    await helper.menu.find(t('moderation.notes.gui.button-count', 1))
    assert.ok(!noted.menu.item(t('moderation.notes.gui.button-count', 1)), String(noted.menu))

    // The others are told when they join, they themselves are not.
    const since = helper.now()
    noted = await noted.rejoin()
    await helper.sees(t('moderation.notes.join-alert', 'NotedMod', 1), { since })
    await server.tick()
    assert.ok(!noted.saw(t('moderation.notes.join-alert', 'NotedMod', 1)), 'told about the note')

    const operator = await server.join('NotedOp', { op: true })
    await helper.run('/admin notes NotedOp add pays the server', t('moderation.notes.added', 'NotedOp', ANY))
    await operator.run('/admin notes NotedOp', t('moderation.notes.entry', ANY, 'pays the server', 'NoteHelper', ANY))
  })
})
