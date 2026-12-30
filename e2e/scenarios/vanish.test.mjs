import { ANY, assert, stays, suite, t, until } from '../lib/harness.mjs'

/** What the game itself writes when somebody comes or goes. */
const joined = name => `${name} joined the game`
const left = name => `${name} left the game`

suite('vanish', ({ server, scenario }) => {
  scenario('vanished players are gone for guests and visible for staff, whoever joined first', async () => {
    const ghost = await server.join('Ghost', { op: true })
    const guest = await server.join('EarlyGuest')
    const staff = await server.join('EarlyStaff', { permissions: ['bypass.vanish'] })
    await gather('Ghost', ['EarlyGuest', 'EarlyStaff'])
    await sees(guest, 'Ghost')
    await sees(staff, 'Ghost')

    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await seesNot(guest, 'Ghost')
    await stays(() => staff.lists('Ghost') && staff.entity('Ghost'), { message: 'staff to go on seeing the vanished player' })

    const lateGuest = await server.join('LateGuest')
    const lateStaff = await server.join('LateStaff', { permissions: ['bypass.vanish'] })
    await gather('Ghost', ['LateGuest', 'LateStaff'])
    await sees(lateStaff, 'Ghost')
    await sees(lateGuest, 'EarlyGuest')
    assert.ok(!lateGuest.lists('Ghost') && !lateGuest.entity('Ghost'), 'somebody who joins later sees the vanished player')

    await ghost.run('/vanish', t('moderation.result.vanish-off'))
    for (const viewer of [guest, staff, lateGuest, lateStaff]) await sees(viewer, 'Ghost')
  })

  scenario('the numbers of a world do not tell that somebody is there', async () => {
    const ghost = await server.join('CountGhost', { op: true })
    const helper = await server.join('CountHelper', { permissions: ['worlds.view'] })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await seesNot(helper, 'CountGhost')
    const command = 'admin world world info'
    const line = t('commands.world.info.chunks-entities', ANY, ANY)
    const entities = text => Number(/entities: (\d+)/.exec(text)[1])
    // Animals come and go: until both have counted at the same moment.
    await until(async () => entities(await server.query(command)) === entities(await helper.run(`/${command}`, line)) + 1,
      { message: 'one entity less for whoever does not see the vanished player' })
    await helper.run(`/${command}`, t('commands.world.info.players', 1))
    await ghost.run('/vanish', t('moderation.result.vanish-off'))
    await until(async () => entities(await server.query(command)) === entities(await helper.run(`/${command}`, line)),
      { message: 'the same number for both' })
  })

  scenario('leaving and coming back happens unnoticed, and the player stays vanished', async () => {
    let ghost = await server.join('QuietGhost', { op: true })
    const guest = await server.join('QuietGuest', { permissions: ['moderation.notes'] })
    const staff = await server.join('QuietStaff', { permissions: ['bypass.vanish', 'moderation.notes'] })
    await staff.run('/admin notes QuietGhost add likes to watch', t('moderation.notes.added', 'QuietGhost', ANY))
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await seesNot(guest, 'QuietGhost')

    const since = guest.now()
    const before = staff.now()
    ghost = await ghost.rejoin()
    await staff.sees(t('moderation.notes.join-alert', 'QuietGhost', 1), { since: before })
    await gather('QuietGhost', ['QuietGuest', 'QuietStaff'])
    await sees(staff, 'QuietGhost')
    await stays(() => !guest.lists('QuietGhost') && !guest.entity('QuietGhost'), { message: 'the player to stay hidden after rejoining' })
    assert.ok(!guest.saw(left('QuietGhost'), since) && !guest.saw(joined('QuietGhost'), since), 'a guest was told about the vanished player')
    assert.ok(!guest.saw(t('moderation.notes.join-alert', 'QuietGhost', 1), since), 'the hint about the notes tells that they are here')

    await ghost.run('/vanish', t('moderation.result.vanish-off'))
    await sees(guest, 'QuietGhost')
    ghost = await ghost.rejoin()
    await guest.sees(joined('QuietGhost'), { since })
    await gather('QuietGhost', ['QuietGuest'])
    await sees(guest, 'QuietGhost')
  })

  scenario('a permission given or taken counts without rejoining', async () => {
    const ghost = await server.join('RankGhost', { op: true })
    const helper = await server.join('RankHelper')
    await gather('RankGhost', ['RankHelper'])
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await seesNot(helper, 'RankGhost')
    await server.permission('RankHelper', 'bypass.vanish', true)
    await sees(helper, 'RankGhost')
    await server.permission('RankHelper', 'bypass.vanish', false)
    await seesNot(helper, 'RankGhost')
    await ghost.run('/vanish', t('moderation.result.vanish-off'))
    await sees(helper, 'RankGhost')
  })

  scenario('the tab completion does not give vanished players away', async () => {
    const ghost = await server.join('TabGhost', { op: true })
    const guest = await server.join('TabGuest')
    const staff = await server.join('TabStaff', { op: true })
    await until(async () => (await completions(guest, '/report ')).includes('TabGhost'), { message: 'the visible player to be offered' })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await seesNot(guest, 'TabGhost')
    const offered = await completions(guest, '/report ')
    assert.ok(offered.includes('TabStaff') && !offered.includes('TabGhost'), `offered: ${offered.join(', ')}`)
    assert.ok((await completions(staff, '/report ')).includes('TabGhost'), 'staff who see the player are not offered the name')
    await ghost.run('/vanish', t('moderation.result.vanish-off'))
  })

  scenario('the player list in the menu shows vanished players to staff who may see them', async () => {
    const ghost = await server.join('ListGhost', { op: true })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    assert.ok(await isListedFor(await server.join('ListStaff', { op: true }), 'ListGhost'))
    await ghost.run('/vanish', t('moderation.result.vanish-off'))
  })

  scenario('the player list in the menu hides vanished players from everybody else', async () => {
    const ghost = await server.join('HiddenGhost', { op: true })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    const helper = await server.join('ListHelper', { permissions: ['menu.open', 'players.view'] })
    assert.ok(!await isListedFor(helper, 'HiddenGhost'), 'HiddenGhost is in the list')
  })

  scenario('still vanished after a restart, for everybody who joins', async () => {
    let ghost = await server.join('OldGhost', { op: true })
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    await server.restart()
    const guest = await server.join('NewGuest')
    const since = guest.now()
    ghost = await server.join('OldGhost')
    const staff = await server.join('NewStaff', { permissions: ['bypass.vanish'] })
    await gather('OldGhost', ['NewGuest', 'NewStaff'])
    await sees(staff, 'OldGhost')
    assert.ok(!guest.lists('OldGhost') && !guest.entity('OldGhost') && !guest.saw(joined('OldGhost'), since))
    await ghost.run('/vanish', t('moderation.result.vanish-off'))
    await sees(guest, 'OldGhost')
  })

  /** What the game offers after pressing tab behind `text`. */
  async function completions (player, text) {
    return (await player.bot.tabComplete(text)).map(match => match.match ?? match)
  }

  async function isListedFor (viewer, name) {
    const menu = await viewer.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.players.name'), t('players.gui.home.title'))
    await until(() => menu.names.some(item => item.includes(viewer.name)), { message: () => `the player list. ${menu}` })
    return menu.names.some(item => item.includes(name))
  }

  /** Everybody in one place, so whoever may see the other one has them as an entity. */
  async function gather (name, others) {
    for (const other of others) await server.query(`tp ${other} ${name}`)
  }

  async function sees (viewer, name) {
    await until(() => viewer.lists(name) && viewer.entity(name),
      { message: () => `${viewer.name} to see ${name} (tab list: ${viewer.lists(name)}, entity: ${Boolean(viewer.entity(name))})` })
  }

  async function seesNot (viewer, name) {
    await until(() => !viewer.lists(name) && !viewer.entity(name),
      { message: () => `${name} to disappear for ${viewer.name} (tab list: ${viewer.lists(name)}, entity: ${Boolean(viewer.entity(name))})` })
  }
})
