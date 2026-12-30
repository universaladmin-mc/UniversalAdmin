import { assert, suite, t, until } from '../lib/harness.mjs'

/** The plugin looks every two seconds; the rest is for a slow machine. */
const SOON = { timeout: 4_000 }
const LOST = toggle => t('moderation.enforcement.permission-lost', t(`moderation.toggle.${toggle}`))

suite('lost-permission', ({ server, scenario }) => {
  scenario('/deop ends vanish and godmode within seconds', async () => {
    const guest = await server.join('Witness')
    const former = await server.join('Former', { op: true })
    await former.run('/vanish', t('moderation.result.vanish-on'))
    await former.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    await until(() => !guest.lists('Former'), { message: 'the player to vanish' })

    const since = former.now()
    await server.query('deop Former')
    await until(() => guest.lists('Former'), { ...SOON, message: 'the player to be visible again' })
    await until(async () => await server.nbt('Former', 'Invulnerable') === '0b', { ...SOON, message: 'godmode to end' })
    await former.sees(LOST('vanish'), { since })
    await former.sees(LOST('godmode'), { since })

    // Neither comes back with the next login, nor with the rank.
    const again = await former.rejoin()
    await until(() => guest.lists('Former'), { message: 'the player to be visible after rejoining' })
    assert.equal(await server.nbt('Former', 'Invulnerable'), '0b')
    await server.query('op Former')
    await again.run('/vanish', t('moderation.result.vanish-on'))
    await again.run('/vanish', t('moderation.result.vanish-off'))
  })

  scenario('/deop ends staff mode and gives the inventory back', async () => {
    const guest = await server.join('StaffWitness')
    const former = await server.join('FormerStaff', { op: true })
    await server.query('item replace entity FormerStaff hotbar.2 with minecraft:emerald 9')
    await server.query('xp set FormerStaff 4 levels')
    const before = await server.belongings('FormerStaff')
    await former.enterStaffMode()
    await until(() => !guest.lists('FormerStaff'), { message: 'staff mode to vanish the player' })

    const since = former.now()
    await server.query('deop FormerStaff')
    await former.sees(LOST('staff-mode'), { since, ...SOON })
    assert.deepEqual(await server.belongings('FormerStaff'), before)
    await until(() => guest.lists('FormerStaff'), { message: 'the player to be visible again' })
    assert.equal(await server.nbt('FormerStaff', 'Invulnerable'), '0b')
  })

  scenario('/deop ends the nick, and it does not come back', async () => {
    const guest = await server.join('NickWitness')
    const former = await server.join('FormerNick', { op: true })
    await former.run('/nick Moonlight own', t('nick.set-own-skin', 'Moonlight'))
    await until(() => guest.lists('Moonlight'), { message: 'the nick' })

    const since = former.now()
    await server.query('deop FormerNick')
    await former.sees(t('nick.lost-permission', 'Moonlight'), { since, ...SOON })
    await until(() => guest.lists('FormerNick') && !guest.lists('Moonlight'), { ...SOON, message: 'the real name to be back' })

    await former.rejoin()
    await until(() => guest.lists('FormerNick'), { message: 'the player to be back' })
    assert.ok(!guest.lists('Moonlight'))
  })

  scenario('/deop on the death screen ends the nick, and the respawn does not bring it back', async () => {
    const guest = await server.join('GraveWitness')
    const former = await server.join('FormerGrave', { op: true })
    await former.run('/nick Moonshade own', t('nick.set-own-skin', 'Moonshade'))
    const { respawn } = former.bot
    former.bot.respawn = () => {}
    await former.die({ respawn: false })

    const since = former.now()
    await server.query('deop FormerGrave')
    await former.sees(t('nick.lost-permission', 'Moonshade'), { since, ...SOON })
    former.bot.isAlive = false
    respawn()
    await until(async () => await server.nbt('FormerGrave', 'Health') === '20.0f', { message: 'the player to respawn' })
    await until(() => guest.lists('FormerGrave') && !guest.lists('Moonshade'), { message: 'the real name to be back' })
    assert.equal(await server.nbt('Moonshade', 'Health'), null)
    await server.tick()
    assert.ok(guest.lists('FormerGrave') && !guest.lists('Moonshade'))

    await former.rejoin()
    await until(() => guest.lists('FormerGrave'), { message: 'the player to be back' })
    assert.ok(!guest.lists('Moonshade'))
  })

  scenario('a page that is open ends with the permission for it, and says so', async () => {
    const former = await server.join('PageFormer', { permissions: ['menu.open', 'players.view', 'moderation.use', 'moderation.view', 'moderation.warn', 'settings.manage'] })
    for (const reason of ['one', 'two']) await server.command(`warn PageFormer ${reason}`, t('moderation.result.warn', 'PageFormer', reason))
    const { menu } = former

    // A list: the next page and "refresh" ask again.
    await former.open('/admin player PageFormer', 'PageFormer')
    await menu.open(t('moderation.gui.moderate.history-count', 2), t('moderation.gui.list.title.all'))
    await server.permission('PageFormer', 'moderation.view', false)
    let since = former.now()
    await menu.click(t('gui.refresh'))
    await former.sees(t('gui.not-allowed'), { since })
    await until(() => !menu.isOpen, { message: () => `the list to close. ${menu}` })

    // A button only: the page stays, without it.
    await former.open('/admin moderate PageFormer', t('moderation.gui.moderate.title', 'PageFormer'))
    await menu.find(t('moderation.gui.moderate.warn'))
    await server.permission('PageFormer', 'moderation.warn', false)
    since = former.now()
    await menu.click(t('moderation.gui.moderate.warn'))
    await former.sees(t('error.no-permission'), { since })
    await menu.gone(t('moderation.gui.moderate.warn'))

    // The settings: a click changes nothing and is not silent about it.
    await former.open('/admin settings', t('settings.gui.home.title'))
    await menu.open(t('settings.topic.reports.name'), t('settings.topic.reports.name'))
    await server.permission('PageFormer', 'settings.manage', false)
    since = former.now()
    await menu.click(new RegExp(`^${t('settings.entry.reports.notify-sound.name').pattern}: `))
    await former.sees(t('gui.not-allowed'), { since })
  })

  scenario('who loses the permission while offline comes back as a normal player', async () => {
    const guest = await server.join('OfflineWitness')
    let former = await server.join('OfflineFormer', { op: true })
    await former.run('/vanish', t('moderation.result.vanish-on'))
    await former.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    await former.quit()
    await server.query('deop OfflineFormer')
    former = await server.join('OfflineFormer')
    await until(() => guest.lists('OfflineFormer'), { ...SOON, message: 'the player to be visible' })
    await until(async () => await server.nbt('OfflineFormer', 'Invulnerable') === '0b', { ...SOON, message: 'godmode to end' })
  })
})
