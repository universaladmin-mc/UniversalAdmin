import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'
import { ANNOUNCEMENT, AT_FOUR, COMMANDS, EVERY_MINUTE, RESTART, fillInTask, planTask } from '../lib/tasks.mjs'

const STAFF = ['menu.open', 'schedule.view', 'schedule.manage']

// The harness writes a config.yml, which makes this an updated server: there the ranks have what they had in 2.3.
suite('schedule', { config: { 'schedule.console-commands': true, 'ranks.rights-version': '2.4' } }, ({ server, scenario }) => {
  scenario('an announcement comes on the minute; only staff hear of a task that fails', async () => {
    const admin = await server.join('NewsAdmin', { op: true })
    const guest = await server.join('NewsGuest')
    const since = { admin: admin.now(), guest: guest.now() }
    await planTask(admin, COMMANDS, { task_name: 'Broken', commands: 'nosuchcommand abc' }, EVERY_MINUTE)
    await planTask(admin, ANNOUNCEMENT, { task_name: 'Hourly news', texts: 'the first news\n<red>the second news' }, EVERY_MINUTE)

    await guest.sees('the first news', { since: since.guest, timeout: 70_000 })
    assert.ok(new Date().getSeconds() < 10, `on the minute, not at ${new Date().toISOString()}`)
    await admin.sees(t('schedule.failed', 'Broken', ANY), { since: since.admin })
    assert.ok(!guest.saw('Broken', since.guest), guest.transcript(since.guest))

    // By hand it goes on with the next text.
    await admin.run('/admin schedule disable broken', t('schedule.done.disabled', 'Broken'))
    await admin.run('/admin schedule run hourly-news', /./)
    await guest.sees(/^the second news$/, { since: since.guest })
    await admin.run('/admin schedule disable hourly-news', t('schedule.done.disabled', 'Hourly news'))
  })

  scenario('a countdown is postponed with one click, once; the second click says who was first', async () => {
    const admin = await server.join('NightAdmin', { op: true })
    const other = await server.join('NightOther', { op: true })
    const builder = await server.join('NightBuilder', { permissions: STAFF })
    const guest = await server.join('NightGuest')
    await planTask(admin, RESTART, { task_name: 'Night', warnings: '15m, 5m, 1m, 10s' }, AT_FOUR)

    const since = guest.now()
    const notice = t('schedule.notify', 'Night', ANY, ANY, ANY)
    const offers = Promise.all([admin, other, builder].map(player => player.offered(notice)))
    await admin.run('/admin schedule run night', t(`${RESTART}.started`, ANY))
    await guest.sees(t('server.action.countdown-warning-minutes', ANY, 15), { since })
    const [forAdmin, forOther, forBuilder] = await offers
    assert.equal(forAdmin.length, 3, `skip, 30 minutes, an hour: ${forAdmin}`)
    assert.equal(forBuilder.length, 1, `postponing takes the permission to restart: ${forBuilder}`)

    const postpone = forAdmin.find(command => command.includes(' 30m '))
    assert.ok(forOther.includes(postpone))
    await admin.run(postpone, t('schedule.done.postponed', 'Night', ANY))
    await guest.sees(t(`${RESTART}.moved`, ANY), { since })
    await other.run(postpone, t('schedule.error.already-postponed', 'Night', 'NightAdmin', ANY))
    await builder.run(forBuilder[0], t('schedule.error.already-postponed', 'Night', 'NightAdmin', ANY))
    await server.command('admin server cancel', t('server.action.nothing-pending'))
    await admin.run('/admin schedule disable night', t('schedule.done.disabled', 'Night'))
  })

  scenario('a restart counts down and takes the server down; it does not come again after the start', async () => {
    const admin = await server.join('DownAdmin', { op: true })
    const guest = await server.join('DownGuest')
    await planTask(admin, RESTART, { task_name: 'Down', warnings: '3s' }, AT_FOUR)
    const since = guest.now()
    admin.say('/admin schedule run down')
    await guest.sees(t('server.action.countdown-warning', ANY, 3), { since })
    // There is no script that could start it again.
    await until(() => !server.process, { timeout: 60_000, message: 'the server to go down' })

    await server.start()
    // Right after the start the tasks are still being read.
    await until(async () => !appearsIn(t('schedule.gui.loading'), await server.query('admin schedule info down')), { message: 'the tasks to be loaded' })
    const info = await server.query('admin schedule info down')
    assert.ok(appearsIn(t('commands.schedule.info-last', ANY, t(`${RESTART}.started`, ANY)), info), info)
    await server.command('admin server cancel', t('server.action.nothing-pending'))
    await server.command('admin schedule disable down', t('schedule.done.disabled', 'Down'))
  })

  scenario('a time that has passed is refused for once and means tomorrow for daily; no restart right after a start', async () => {
    const admin = await server.join('ClockAdmin', { op: true })
    const passed = new Date(Date.now() - 60_000)
    await fillInTask(admin, ANNOUNCEMENT, { task_name: 'Early', texts: 'too late' }, ['once', { date: day(passed), time: time(passed) }])
    const again = await until(() => admin.form?.body.some(line => appearsIn(t('schedule.error.time-past'), line)) && admin.form,
      { message: () => `the form to say that the time has passed. ${admin.form} ${admin.form?.body}` })
    again.cancel()

    await planTask(admin, ANNOUNCEMENT, { task_name: 'Tomorrow', texts: 'good morning' }, ['daily', { times: time(passed) }])
    const info = await server.query('admin schedule info tomorrow')
    assert.match(info, /\b23 h/)

    // The server may have been running for a while, if the scenarios before took long.
    await server.restart()
    const back = await server.join('ClockAdmin')
    const soon = new Date(Date.now() + 120_000)
    await fillInTask(back, RESTART, { task_name: 'Soon', warnings: '10s' }, ['once', { date: day(soon), time: time(soon) }])
    const refused = await until(() => back.form?.body.some(line => appearsIn(t('schedule.error.just-started', ANY), line)) && back.form,
      { message: () => `the form to name the first possible time. ${back.form} ${back.form?.body}` })
    refused.cancel()
    assert.ok(!(await server.query('admin schedule list')).includes('Soon'))
  })

  scenario('nobody plans or starts what they may not do by hand', async () => {
    const admin = await server.join('RightsAdmin', { op: true })
    const builder = await server.join('RightsBuilder', { permissions: [...STAFF, 'server.broadcast'] })
    const viewer = await server.join('RightsViewer', { permissions: ['menu.open', 'schedule.view'] })
    await planTask(admin, RESTART, { task_name: 'Not yours', warnings: '10m' }, AT_FOUR)

    await builder.open('/admin schedule', t('schedule.gui.title'))
    await builder.menu.open(t('schedule.gui.new'), t('schedule.gui.new-title'))
    assert.ok(builder.menu.item(t(`${ANNOUNCEMENT}.name`)))
    for (const kind of [RESTART, COMMANDS]) assert.equal(builder.menu.item(t(`${kind}.name`)), undefined, kind)
    await builder.run('/admin schedule run not-yours', t('schedule.error.not-allowed', 'universaladmin.server.restart'))
    // Stopping something takes less.
    await builder.run('/admin schedule disable not-yours', t('schedule.done.disabled', 'Not yours'))
    await builder.run('/admin schedule enable not-yours', t('schedule.error.not-allowed', 'universaladmin.server.restart'))

    await viewer.open('/admin schedule', t('schedule.gui.title'))
    await viewer.menu.find(/Not yours/)
    assert.equal(viewer.menu.item(t('schedule.gui.new')), undefined)
    await server.command('admin server cancel', t('server.action.nothing-pending'))
  })

  scenario('the page of a task keeps its buttons: what cannot be done says why, and switching off is taken back from the chat', async () => {
    const admin = await server.join('PageAdmin', { op: true })
    await planTask(admin, ANNOUNCEMENT, { task_name: 'Page news', texts: 'hello' }, AT_FOUR)
    await admin.open('/admin schedule', t('schedule.gui.title'))
    await admin.menu.open(t('schedule.gui.entry-on', 'Page news'), t('schedule.gui.task-title', 'Page news'))
    const works = await admin.menu.find(t('schedule.gui.skip'))

    const switchedOff = admin.now()
    await admin.menu.click(switched('on'))
    await admin.menu.find(switched('off'))
    const useless = await admin.menu.find(t('schedule.gui.skip'))
    assert.equal(useless.slot, works.slot)
    assert.notEqual(useless.type, works.type)
    assert.ok(useless.lore.some(line => appearsIn(t('schedule.gui.state-off'), line)), useless.lore.join(' | '))

    await admin.press(t('schedule.done.disabled', 'Page news'), { since: switchedOff })
    await admin.sees(t('schedule.done.enabled', 'Page news'), { since: switchedOff })
    await admin.open('/admin schedule', t('schedule.gui.title'))
    await admin.menu.open(t('schedule.gui.entry-on', 'Page news'), t('schedule.gui.task-title', 'Page news'))

    // A run that is left out does not come back: that is asked first.
    await admin.menu.open(t('schedule.gui.skip'), t('schedule.gui.skip-title', 'Page news'))
    const since = admin.now()
    await admin.menu.click(t('schedule.gui.skip'))
    await admin.sees(t('schedule.done.skipped', 'Page news', ANY, ANY), { since })
    await admin.menu.shown(t('schedule.gui.task-title', 'Page news'))
  })

  scenario('two who change the same task: the second one is told and sees what the first one made of it', async () => {
    const faster = await server.join('FastAdmin', { op: true })
    const slower = await server.join('SlowAdmin', { op: true })
    await planTask(faster, ANNOUNCEMENT, { task_name: 'Shared news', texts: 'hello' }, AT_FOUR)
    const page = [t('schedule.gui.entry-on', 'Shared news'), t('schedule.gui.task-title', 'Shared news')]
    for (const admin of [faster, slower]) {
      await admin.open('/admin schedule', t('schedule.gui.title'))
      await admin.menu.open(...page)
    }
    await slower.menu.click(t('schedule.gui.edit-what'))
    const old = await slower.asked(t('schedule.form.title.edit', ANY))

    let since = faster.now()
    await faster.menu.click(t('schedule.gui.edit-what'))
    ;(await faster.asked(t('schedule.form.title.edit', ANY))).submit({ task_name: 'Shared news', texts: 'good morning' })
    await faster.sees(t('schedule.done.edited', 'Shared news', ANY), { since })

    since = slower.now()
    old.submit({ task_name: 'Lost news', texts: 'hello' })
    await slower.sees(t('schedule.error.changed-meanwhile', 'Shared news'), { since })
    await slower.menu.shown(page[1])
    await slower.menu.find(/./, item => item.lore.join(' ').includes('good morning'))

    // Whoever has seen it changes it.
    await slower.menu.click(t('schedule.gui.edit-what'))
    ;(await slower.asked(t('schedule.form.title.edit', ANY))).submit({ task_name: 'Shared news', texts: 'good evening' })
    await slower.sees(t('schedule.done.edited', 'Shared news', ANY), { since })
  })

  scenario('a moderator sees the tasks, an admin plans them - but no console commands', async () => {
    await server.query('e2e permission RankMod uarank.moderator true')
    await server.query('e2e permission RankAdmin uarank.admin true')
    const admin = await server.join('RankAdmin')
    const moderator = await server.join('RankMod')
    await planTask(admin, ANNOUNCEMENT, { task_name: 'By an admin', texts: 'hello' }, AT_FOUR)
    await admin.open('/admin schedule', t('schedule.gui.title'))
    await admin.menu.open(t('schedule.gui.new'), t('schedule.gui.new-title'))
    assert.ok(admin.menu.item(t(`${RESTART}.name`)))
    for (const kind of [COMMANDS, 'server.task.stop']) assert.equal(admin.menu.item(t(`${kind}.name`)), undefined, kind)

    await moderator.open('/admin schedule', t('schedule.gui.title'))
    await moderator.menu.find(/By an admin/)
    assert.equal(moderator.menu.item(t('schedule.gui.new')), undefined)
  })

  scenario('the audit log says what was planned, down to the last command', async () => {
    const admin = await server.join('LogAdmin', { op: true })
    await planTask(admin, COMMANDS, { task_name: 'Harmless', commands: 'say hello\ntime set day' }, AT_FOUR)
    await admin.open('/admin', t('gui.main-menu.title'))
    await admin.menu.open(t('menu.core.audit-log.name'), t('audit.gui.title'))
    const entry = await admin.menu.find(/./, item => item.lore.concat(item.name).some(line => line.includes('Harmless')))
    await admin.menu.clickSlot(entry.slot)
    await admin.menu.shown(t('audit.gui.detail-title'))
    const change = await admin.menu.find(t('audit.gui.field.after'))
    for (const line of ['say hello', 'time set day']) assert.ok(change.lore.includes(line), `${line}: ${change.lore}`)
  })
})

/** The switch on the page of a task: "This task: on". */
function switched (state) {
  return new RegExp(`^${t('schedule.gui.switch').pattern}: ${t(`gui.${state}`).pattern}$`)
}

/** The day and the minute of a moment on the clock of this machine, which is also the server's. */
function day (moment) {
  return [moment.getFullYear(), moment.getMonth() + 1, moment.getDate()].map(number => String(number).padStart(2, '0')).join('-')
}

function time (moment) {
  return [moment.getHours(), moment.getMinutes()].map(number => String(number).padStart(2, '0')).join(':')
}
