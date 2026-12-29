import { ANY, appearsIn, assert, suite, t, until } from '../lib/harness.mjs'

// "own" keeps the player's skin: looking one up needs Mojang's servers, and the tests reach nobody.
suite('nick', ({ server, scenario }) => {
  scenario('a nick replaces the name everywhere, until it is taken off', async () => {
    const star = await server.join('RealStar', { op: true })
    const guest = await server.join('NickGuest')
    const early = guest.now()
    await star.run('/nick Moonlight own', t('nick.set-own-skin', 'Moonlight'))
    await until(() => guest.lists('Moonlight') && !guest.lists('RealStar'), { message: 'the new name in the tab list' })
    await server.query('execute at NickGuest run tp Moonlight ~1 ~ ~')
    await until(() => guest.entity('Moonlight') && !guest.entity('RealStar'), { message: 'the new name above the head' })
    star.say('hello from the moon')
    const line = await guest.sees('hello from the moon', { since: early })
    assert.match(line, /Moonlight/)

    // Whoever joins later never sees the real name either.
    const late = await server.join('NickLate')
    await until(() => late.lists('Moonlight'), { message: 'the nick in the tab list' })
    assert.ok(!late.lists('RealStar'))
    assert.ok(!guest.saw('RealStar', early) && !late.saw('RealStar'), 'the real name was in the chat')

    // Staff find out, others do not.
    const staff = await server.join('NickStaff', { permissions: ['nick.see', 'nick.use'] })
    await staff.run('/nick list', t('nick.list-entry', 'Moonlight', 'RealStar', ANY))
    await guest.run('/nick list', /./)
    assert.ok(!guest.saw('RealStar', early))

    // Whoever reports the nick is told what came of it, not who it was.
    await guest.run('/report Moonlight sings too loud', t('reports.filed', 'Moonlight'))
    await server.command('admin reports resolve 1', t('reports.resolved', 1, 'RealStar'))
    await guest.sees(t('reports.notify.reporter-resolved', 'sings too loud'), { since: early })
    assert.ok(!guest.saw('RealStar', early), 'the report gave the real name away')

    await star.run('/unnick', t('nick.cleared', 'Moonlight'))
    await until(() => guest.lists('RealStar') && !guest.lists('Moonlight'), { message: 'the real name to be back' })
  })

  scenario('a nick survives rejoining and a restart, and nobody is told who it is', async () => {
    let star = await server.join('KeepStar', { op: true })
    const guest = await server.join('KeepGuest')
    await star.run('/nick Sunshine own', t('nick.set-own-skin', 'Sunshine'))
    await until(() => guest.lists('Sunshine'), { message: 'the nick' })
    let since = guest.now()
    // Not rejoin(): the server knows the player by the nick now.
    star.leave()
    await until(() => !guest.lists('Sunshine'), { message: 'the player to leave' })
    star = await server.join('KeepStar')
    await until(() => guest.lists('Sunshine') && !guest.lists('KeepStar'), { message: 'the nick to be back' })
    await guest.sees('Sunshine joined the game', { since })
    assert.ok(!guest.saw('KeepStar', since), guest.transcript(since))

    await server.restart()
    const watcher = await server.join('KeepWatcher')
    since = watcher.now()
    star = await server.join('KeepStar')
    await until(() => watcher.lists('Sunshine') && !watcher.lists('KeepStar'), { message: 'the nick after the restart' })
    assert.ok(!watcher.saw('KeepStar', since), watcher.transcript(since))
    await star.run('/unnick', t('nick.cleared', 'Sunshine'))
  })

  scenario('names that would confuse people are refused', async () => {
    const star = await server.join('PickyStar', { op: true })
    await server.join('Somebody')
    await star.run('/nick a own', t('nick.invalid-name', 'a'))
    await star.run('/nick bad-name! own', t('nick.invalid-name', 'bad-name!'))
    await star.run('/nick PickyStar own', t('nick.own-name'))
    await star.run('/nick Somebody own', /Somebody/)
    assert.ok(!star.saw(t('nick.set-own-skin', 'Somebody')))
    await star.run('/unnick', t('nick.not-nicked'))
  })

  scenario('staff who may not look behind a nick do not find out in the menus either', async () => {
    const star = await server.join('HiddenStar', { permissions: ['nick.use'] })
    await star.run('/nick Moonbeam own', t('nick.set-own-skin', 'Moonbeam'))
    await server.command('warn HiddenStar too bright', t('moderation.result.warn', 'HiddenStar', 'too bright'))
    const helper = await server.join('NickHelper', { permissions: ['menu.open', 'players.view', 'moderation.use', 'moderation.view'] })
    const { menu } = helper
    const search = async (typed, title) => {
      await helper.open('/admin', t('gui.main-menu.title'))
      await menu.click(t('gui.find-player.button'))
      const form = await helper.asked(t('gui.find-player.title'))
      form.submit({ [form.inputs[0].key]: typed })
      return menu.shown(title)
    }
    const nobody = text => assert.ok(!menu.texts.some(line => line.includes(text)), `"${text}" is on the page. ${menu}`)

    // By the nick they are here, by the real name they are somebody who is not.
    await search('moonb', 'Moonbeam')
    await until(() => menu.texts.some(text => appearsIn(t('players.gui.field.status-online'), text)), { message: () => `the profile of the nick. ${menu}` })
    nobody('HiddenStar')
    await menu.find(t('players.gui.profile.next', ANY))
    await menu.open(t('moderation.gui.moderate.history-count', 1), t('moderation.gui.list.title.all'))
    nobody('HiddenStar')
    await menu.open(/#\d+ - Moonbeam$/, t('moderation.gui.detail.title', 'Moonbeam'))
    nobody('HiddenStar')
    await search('hidden', 'HiddenStar')
    await until(() => menu.texts.some(text => appearsIn(t('players.gui.field.status-offline'), text)), { message: () => `the profile of the real name. ${menu}` })
    nobody('Moonbeam')
    // Nobody comes before or after somebody who is not here.
    assert.ok(!menu.item(t('players.gui.profile.previous', ANY)) && !menu.item(t('players.gui.profile.next', ANY)), `${menu}`)
    await helper.open('/admin player HiddenStar', 'HiddenStar')
    nobody('Moonbeam')

    // A filter asks for a player, too.
    await helper.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.moderation.name'), t('moderation.gui.home.title'))
    await menu.open(t('moderation.gui.home.recent-count', ANY), t('moderation.gui.list.title.all'))
    await menu.open(t('moderation.gui.list.filter.open'), t('moderation.gui.list.filter.page-title'))
    await menu.open(t('gui.filter.online'), t('moderation.gui.list.filter.player-title'))
    await menu.find('Moonbeam')
    nobody('HiddenStar')

    // With the permission one is told both.
    await server.permission('NickHelper', 'nick.see', true)
    await search('hidden', 'HiddenStar')
    await until(() => menu.texts.some(text => appearsIn(t('players.gui.field.status-online'), text)), { message: () => `the profile, online now. ${menu}` })
  })

  scenario('staff end the nick of somebody else, and can punish by the real name', async () => {
    const star = await server.join('RudeStar', { permissions: ['nick.use'] })
    const mod = await server.join('NickMod', { op: true })
    await star.run('/nick Innocent own', t('nick.set-own-skin', 'Innocent'))
    let since = star.now()
    await mod.run('/warn RudeStar mind your tone', t('moderation.result.warn', 'RudeStar', 'mind your tone'))
    await star.sees(t('moderation.enforcement.warned', 'mind your tone'), { since })
    since = star.now()
    await mod.run('/unnick RudeStar', t('nick.cleared-other', 'Innocent', 'RudeStar'))
    await star.sees(t('nick.removed-by-staff'), { since })
    await until(() => mod.lists('RudeStar') && !mod.lists('Innocent'), { message: 'the real name' })
  })
})
