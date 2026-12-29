import { ANY, appearsIn, assert, sleep, suite, t, until } from '../lib/harness.mjs'

// Written from docs/user/modules/backups.md: what it promises, not how it is done.
suite('backups', ({ server, scenario }) => {
  const restored = (name, scope = 'everything') => t('backups.result.restored', ANY, name, t(`backups.scope.${scope}`))

  scenario('what a death cost comes back with one command - a second time only with "confirm"', async () => {
    const staff = await server.join('DeathStaff', { op: true })
    const guest = await server.join('DeathGuest')
    const before = await equip('DeathGuest')
    await dieFarAway(guest)
    assert.deepEqual(items(await server.belongings('DeathGuest')), [], 'the guest still has something')
    const { id } = await newest('DeathGuest', 'death')

    let since = guest.now()
    await staff.run('/admin restore DeathGuest death', restored('DeathGuest'))
    await guest.sees(t('backups.notify.player.everything', ANY), { since })
    assert.deepEqual(await server.belongings('DeathGuest'), before)

    await server.query('clear DeathGuest')
    since = staff.now()
    await staff.run(`/admin restore DeathGuest ${id}`, t('commands.restore.again', id, 'DeathStaff', ANY))
    await server.tick()
    assert.deepEqual(items(await server.belongings('DeathGuest')), [], 'handed out a second time without "confirm"')
    await staff.run(`/admin restore DeathGuest ${id} confirm`, restored('DeathGuest'))
    assert.deepEqual(await server.belongings('DeathGuest'), before)
  })

  scenario('on the death screen it waits for the respawn', async () => {
    const guest = await server.join('ScreenGuest')
    const before = await equip('ScreenGuest')
    const respawn = guest.bot.respawn
    guest.bot.respawn = () => {}
    await dieFarAway(guest, { respawn: false })
    await server.command('admin restore ScreenGuest death', t('backups.result.waiting-respawn', ANY, 'ScreenGuest', ANY))
    respawn.call(guest.bot)
    await has('ScreenGuest', before)
  })

  scenario('who is offline gets it after joining, once', async () => {
    const staff = await server.join('AwayStaff', { op: true })
    let guest = await server.join('AwayGuest')
    const before = await equip('AwayGuest')
    await guest.quit()
    const { id } = await newest('AwayGuest', 'quit')
    guest = await loseEverything('AwayGuest')
    await guest.quit()

    await staff.run(`/admin restore AwayGuest ${id}`, t('backups.result.waiting-join', id, 'AwayGuest', ANY))
    await staff.run(`/admin restore AwayGuest ${id}`, t('backups.action.already-waiting', 'AwayGuest', id, 'AwayStaff'))
    assert.ok(await waits('AwayGuest'), 'the console list does not show the waiting restore')
    const since = staff.now()
    guest = await server.join('AwayGuest')
    await has('AwayGuest', before)
    await guest.sees(t('backups.notify.player.everything', ANY), { since: 0 })
    await staff.sees(t('backups.notify.staff-applied', id, 'AwayGuest'), { since })
    assert.ok(!await waits('AwayGuest'), 'still waiting')

    // Not a second time at the next login.
    await loseEverything('AwayGuest')
    guest = await guest.rejoin()
    await sleep(4_000)
    assert.deepEqual(items(await server.belongings('AwayGuest')), [])
  })

  scenario('a waiting restore survives a restart of the server', async () => {
    const guest = await server.join('RestartGuest')
    const before = await equip('RestartGuest')
    await guest.quit()
    const { id } = await newest('RestartGuest', 'quit')
    await (await loseEverything('RestartGuest')).quit()
    await server.command(`admin restore RestartGuest ${id}`, t('backups.result.waiting-join', id, 'RestartGuest', ANY))
    await server.restart()
    assert.ok(await waits('RestartGuest'), 'forgotten')
    await server.join('RestartGuest')
    await has('RestartGuest', before)
  })

  scenario('a crash right after a waiting restore neither loses nor repeats it', async () => {
    let guest = await server.join('CrashGuest')
    const before = await equip('CrashGuest')
    await guest.quit()
    const { id } = await newest('CrashGuest', 'quit')
    await (await loseEverything('CrashGuest')).quit()
    await server.command(`admin restore CrashGuest ${id}`, t('backups.result.waiting-join', id, 'CrashGuest', ANY))
    await server.join('CrashGuest')
    await until(async () => items(await server.belongings('CrashGuest')).length, { message: 'the restore' })
    server.kill()
    await server.exited
    await server.start()
    // The world was not saved: without the restore they have what they had before it - nothing.
    await server.join('CrashGuest')
    await has('CrashGuest', before)
    guest = await loseEverything('CrashGuest')
    guest = await guest.rejoin()
    await sleep(4_000)
    assert.deepEqual(items(await server.belongings('CrashGuest')), [], 'given a second time')
  })

  scenario('a waiting restore can be cancelled with a click', async () => {
    const staff = await server.join('CancelStaff', { op: true })
    let guest = await server.join('CancelGuest')
    await equip('CancelGuest')
    await guest.quit()
    const { id } = await newest('CancelGuest', 'quit')
    await (await loseEverything('CancelGuest')).quit()
    await staff.run(`/admin restore CancelGuest ${id}`, t('backups.result.waiting-join', id, 'CancelGuest', ANY))
    const menu = await staff.open('/admin backups CancelGuest', t('backups.gui.list.title-of', 'CancelGuest'))
    const since = staff.now()
    await menu.click(t('backups.gui.waiting.title'))
    await staff.sees(t('backups.result.cancelled', id, 'CancelGuest'), { since })
    guest = await server.join('CancelGuest')
    await sleep(4_000)
    assert.deepEqual(items(await server.belongings('CancelGuest')), [])
  })

  scenario('clearing an inventory can be undone, and so can the restore', async () => {
    const staff = await server.join('ClearStaff', { op: true })
    await server.join('ClearGuest')
    const before = await equip('ClearGuest')
    await staff.run('/admin clearinv ClearGuest confirm', /ClearGuest/)
    await until(async () => !items(await server.belongings('ClearGuest')).length, { message: 'the inventory to be empty' })
    const cleared = await newest('ClearGuest', 'before-clear')
    await server.query('give ClearGuest minecraft:cobblestone 5')
    const since = await server.belongings('ClearGuest')

    await staff.run(`/admin restore ClearGuest ${cleared.id}`, restored('ClearGuest'))
    assert.deepEqual(await server.belongings('ClearGuest'), before)
    const undo = await newest('ClearGuest', 'before-restore')
    await staff.run(`/admin restore ClearGuest ${undo.id}`, restored('ClearGuest'))
    assert.deepEqual(await server.belongings('ClearGuest'), since)
  })

  scenario('in staff mode it waits until they leave it, and the staff tools are in no backup', async () => {
    const boss = await server.join('ToolBoss', { op: true })
    const staff = await server.join('ToolStaff', { op: true })
    const before = await equip('ToolStaff')
    await boss.run('/admin backup ToolStaff', t('backups.result.created', ANY, 'ToolStaff'))
    const { id } = await newest('ToolStaff', 'manual')
    await server.query('clear ToolStaff')
    await server.query('give ToolStaff minecraft:cobblestone 7')
    const carried = await server.belongings('ToolStaff')

    await staff.run('/staff', t('moderation.result.staffmode-enter'))
    const own = await newest('ToolStaff', 'before-staff-mode')
    await boss.run('/admin backup ToolStaff', t('backups.action.staff-mode', 'ToolStaff'))
    await boss.run(`/admin restore ToolStaff ${id}`, t('backups.result.waiting-staff-mode', id, 'ToolStaff', ANY))
    const tools = await server.belongings('ToolStaff')
    await sleep(3_000)
    assert.deepEqual(await server.belongings('ToolStaff'), tools, 'something changed during staff mode')
    await staff.run('/staff', t('moderation.result.staffmode-exit'))
    await has('ToolStaff', before)
    // What they carried until then is in the backup from before staff mode already, so there is no second one of it.
    await boss.run(`/admin restore ToolStaff ${own.id}`, restored('ToolStaff'))
    assert.deepEqual(await server.belongings('ToolStaff'), carried)
  })

  scenario('leaving the server in staff mode backs up the own inventory, not the tools', async () => {
    const staff = await server.join('LeaveStaff', { op: true })
    const before = await equip('LeaveStaff')
    await staff.run('/staff', t('moderation.result.staffmode-enter'))
    await staff.quit()
    const [{ id }] = await backupsOf('LeaveStaff')
    await loseEverything('LeaveStaff')
    await server.command(`admin restore LeaveStaff ${id}`, restored('LeaveStaff'))
    assert.deepEqual(await server.belongings('LeaveStaff'), before)
  })

  scenario('two staff restoring the same backup at the same moment hand it out once', async () => {
    const staff = [await server.join('FirstStaff', { op: true }), await server.join('SecondStaff', { op: true })]
    let guest = await server.join('RaceGuest')
    await equip('RaceGuest')
    const refusals = [t('backups.action.restored-meanwhile', ANY, ANY), t('backups.action.busy', 'RaceGuest'), t('commands.restore.again', ANY, ANY, ANY)]
    for (let round = 1; round <= 6; round++) {
      await server.query(`item replace entity RaceGuest hotbar.4 with minecraft:cobblestone ${round}`)
      const before = await server.belongings('RaceGuest')
      await server.command('admin backup RaceGuest', t('backups.result.created', ANY, 'RaceGuest'))
      const { id } = await newest('RaceGuest', 'manual')
      await server.query('clear RaceGuest')
      const since = staff.map(player => player.now())
      const told = guest.now()
      staff.forEach(player => player.say(`/admin restore RaceGuest ${id}`))
      const got = player => player.saw(restored('RaceGuest'), since[staff.indexOf(player)])
      const refused = player => refusals.some(text => player.saw(text, since[staff.indexOf(player)]))
      await until(() => staff.every(player => got(player) || refused(player)), { message: () => `both answers in round ${round}. They saw:\n${staff.map((player, i) => player.transcript(since[i])).join('\n')}` })
      assert.equal(staff.filter(got).length, 1, `restored ${staff.filter(got).length} times in round ${round}`)
      await server.tick()
      assert.deepEqual(await server.belongings('RaceGuest'), before)
      const notices = guest.messages.slice(told).filter(({ text }) => appearsIn(t('backups.notify.player.everything', ANY), text))
      assert.equal(notices.length, 1, 'how often the player was told')
    }

    // The same for somebody who is away: only one can wait.
    const before = await server.belongings('RaceGuest')
    await guest.quit()
    const { id } = (await backupsOf('RaceGuest'))[0]
    await (await loseEverything('RaceGuest')).quit()
    const since = staff.map(player => player.now())
    staff.forEach(player => player.say(`/admin restore RaceGuest ${id} confirm`))
    const waiting = (player, i) => player.saw(t('backups.result.waiting-join', id, 'RaceGuest', ANY), since[i])
    const refused = (player, i) => [t('backups.action.already-waiting', 'RaceGuest', id, ANY), t('backups.action.busy', 'RaceGuest')]
      .some(text => player.saw(text, since[i]))
    await until(() => staff.every((player, i) => waiting(player, i) || refused(player, i)), { message: () => `both answers. They saw:\n${staff.map((player, i) => player.transcript(since[i])).join('\n')}` })
    assert.equal(staff.filter(waiting).length, 1)
    guest = await server.join('RaceGuest')
    await has('RaceGuest', before)
  })

  scenario('only a part of it', async () => {
    const staff = await server.join('PartStaff', { op: true })
    await server.join('PartGuest')
    const before = await equip('PartGuest')
    await staff.run('/admin backup PartGuest', t('backups.result.created', ANY, 'PartGuest'))
    // Nothing changed: no second one.
    await staff.run('/admin backup PartGuest', t('backups.action.unchanged', 'PartGuest', ANY))
    const { id } = await newest('PartGuest', 'manual')
    await loseEverything('PartGuest')

    await staff.run(`/admin restore PartGuest ${id} enderchest`, restored('PartGuest', 'ender-chest'))
    let now = await server.belongings('PartGuest')
    assert.deepEqual(now, { ...now, EnderItems: before.EnderItems, Inventory: [], XpLevel: '0' })
    await staff.run(`/admin restore PartGuest ${id} xp confirm`, restored('PartGuest', 'experience'))
    now = await server.belongings('PartGuest')
    assert.deepEqual(now, { ...now, Inventory: [], XpLevel: before.XpLevel, XpP: before.XpP })
    await staff.run(`/admin restore PartGuest ${id} inventory confirm`, restored('PartGuest', 'inventory'))
    assert.deepEqual(await server.belongings('PartGuest'), before)
  })

  scenario('a single item goes to the player, a second time only after asking', async () => {
    const staff = await server.join('ItemStaff', { op: true })
    await server.join('ItemGuest')
    await equip('ItemGuest')
    await server.command('admin backup ItemGuest', t('backups.result.created', ANY, 'ItemGuest'))
    const { id } = await newest('ItemGuest', 'manual')
    await loseEverything('ItemGuest')
    const menu = await openBackup(staff, 'ItemGuest', id)
    let since = staff.now()
    await menu.click('Old Friend')
    await staff.sees(t('backups.result.item-given', 'ItemGuest', 1, ANY), { since })
    assert.equal(await swords('ItemGuest'), 1)
    assert.equal(await swords('ItemStaff'), 0, 'the staff member got it')

    since = staff.now()
    await openBackup(staff, 'ItemGuest', id)
    await menu.click('Old Friend')
    await menu.find(t('gui.cancel'))
    assert.equal(await swords('ItemGuest'), 1, 'given again without asking')
    await menu.click(t('gui.confirm'))
    await staff.sees(t('backups.result.item-given', 'ItemGuest', 1, ANY), { since })
    assert.equal(await swords('ItemGuest'), 2)

    // The command wants a "confirm" for this backup now, too.
    await staff.run(`/admin restore ItemGuest ${id}`, /confirm/)
    assert.equal(await swords('ItemGuest'), 2)
    assert.equal((await server.belongings('ItemGuest')).XpLevel, '0')
  })

  scenario('two staff clicking the same item at the same moment hand it out once', async () => {
    const staff = [await server.join('ClickOne', { op: true }), await server.join('ClickTwo', { op: true })]
    await server.join('ClickGuest')
    await equip('ClickGuest')
    for (let round = 1; round <= 5; round++) {
      await server.query(`item replace entity ClickGuest hotbar.4 with minecraft:cobblestone ${round}`)
      await server.command('admin backup ClickGuest', t('backups.result.created', ANY, 'ClickGuest'))
      const { id } = await newest('ClickGuest', 'manual')
      await server.query('clear ClickGuest minecraft:diamond_sword')
      for (const player of staff) await openBackup(player, 'ClickGuest', id)
      const slots = staff.map(player => player.menu.item('Old Friend').slot)
      const since = staff.map(player => player.now())
      // The click that opened the page must be long enough ago to count as another one.
      await sleep(400)
      staff.forEach((player, i) => player.menu.clickSlot(slots[i], { hurry: true }))
      await until(() => staff.some((player, i) => player.saw(t('backups.result.item-given', 'ClickGuest', 1, ANY), since[i])),
        { message: () => `the item in round ${round}. They saw:\n${staff.map((player, i) => player.transcript(since[i])).join('\n')}` })
      await sleep(1_000)
      assert.equal(await swords('ClickGuest'), 1, `round ${round}`)
      for (const player of staff) await player.menu.close()
    }
  })

  scenario('no single items while a restore is waiting', async () => {
    const staff = await server.join('WaitStaff', { op: true })
    const other = await server.join('WaitTarget', { op: true })
    const before = await equip('WaitTarget')
    await server.command('admin backup WaitTarget', t('backups.result.created', ANY, 'WaitTarget'))
    const { id } = await newest('WaitTarget', 'manual')
    await other.run('/staff', t('moderation.result.staffmode-enter'))
    await staff.run(`/admin restore WaitTarget ${id}`, t('backups.result.waiting-staff-mode', id, 'WaitTarget', ANY))
    const menu = await openBackup(staff, 'WaitTarget', id)
    const since = staff.now()
    await menu.clickSlot(menu.item('Old Friend').slot)
    await sleep(1_500)
    assert.ok(!staff.saw(t('backups.result.item-given', 'WaitTarget', 1, ANY), since), 'an item was given out')
    await other.run('/staff', t('moderation.result.staffmode-exit'))
    await has('WaitTarget', before)
  })

  scenario('a vanished player is offline for staff who cannot see them', async () => {
    let ghost = await server.join('BackupGhost', { op: true })
    const before = await equip('BackupGhost')
    await server.command('admin backup BackupGhost', t('backups.result.created', ANY, 'BackupGhost'))
    const { id } = await newest('BackupGhost', 'manual')
    await ghost.run('/vanish', t('moderation.result.vanish-on'))
    ghost = await ghost.rejoin()
    await loseEverything('BackupGhost')
    // From now on this is one the helper may not know of: it was taken since the ghost came online.
    await server.query('give BackupGhost minecraft:cobblestone 3')
    await server.command('admin backup BackupGhost', t('backups.result.created', ANY, 'BackupGhost'))
    const secret = await newest('BackupGhost', 'manual')
    const carried = await server.belongings('BackupGhost')
    const helper = await server.join('BlindHelper', { permissions: ['menu.open', 'backups.view', 'backups.create', 'backups.restore', 'backups.take'] })
    const since = helper.now()
    await helper.run('/admin backup BackupGhost', t('backups.action.offline', 'BackupGhost'))
    await helper.run(`/admin restore BackupGhost ${id}`, t('backups.result.waiting-join', id, 'BackupGhost', ANY))
    await helper.run(`/admin restore BackupGhost ${secret.id}`, t('commands.restore.none', 'BackupGhost', secret.id))
    await sleep(3_000)
    assert.deepEqual(await server.belongings('BackupGhost'), carried, 'restored at once: the helper knows now that they are here')
    assert.ok(!helper.saw(t('backups.notify.staff-applied', id, 'BackupGhost'), since))
    await ghost.rejoin()
    await has('BackupGhost', before)
  })

  scenario('who may only look can look, not restore', async () => {
    const helper = await server.join('LookHelper', { permissions: ['menu.open', 'backups.view'] })
    const guest = await server.join('LookGuest')
    const before = await equip('LookGuest')
    await server.command('admin backup LookGuest', t('backups.result.created', ANY, 'LookGuest'))
    const { id } = await newest('LookGuest', 'manual')
    for (const command of [`/admin restore LookGuest ${id}`, '/admin backup LookGuest']) await helper.run(command, t('error.no-permission'))
    await helper.open('/admin backups LookGuest', t('backups.gui.list.title-of', 'LookGuest'))
    await guest.run('/admin backups LookGuest', /./)
    assert.ok(!guest.menu.isOpen, 'a guest sees backups')
    assert.deepEqual(await server.belongings('LookGuest'), before)
  })

  // --- Helpers -----------------------------------------------------------------

  /** With something in the ender chest, too. */
  async function equip (name) {
    await server.query(`item replace entity ${name} enderchest.3 with minecraft:emerald 21`)
    return server.equip(name)
  }

  /** Everything in the inventory, worn or in the off hand - not the ender chest. */
  function items ({ Inventory, equipment }) { return [...(Inventory ?? []), ...Object.values(equipment ?? {})] }

  async function has (name, expected) {
    let now
    await until(async () => {
      now = await server.belongings(name)
      return JSON.stringify(now) === JSON.stringify(expected)
    }, { message: `${name} to have the backup back` }).catch(() => assert.deepEqual(now, expected))
  }

  let graves = 0

  /** Far from the spawn and from other graves: nobody picks up what was dropped. */
  async function dieFarAway (player, options) {
    const x = 300.5 + 200 * graves++
    await server.query(`tp ${player.name} ${x} -60 300.5`)
    await until(() => Math.abs(player.bot.entity.position.x - x) < 1, { message: `${player.name} to arrive` })
    await player.die(options)
  }

  /** Joins if necessary; returns the player. */
  async function loseEverything (name) {
    const known = server.players.get(name)
    const player = known?.online ? known : await server.join(name)
    await server.query(`clear ${name}`)
    await server.query(`item replace entity ${name} enderchest.3 with minecraft:air`)
    await server.query(`xp set ${name} 0 levels`)
    await server.query(`xp set ${name} 0 points`)
    return player
  }

  /** The list in the console, newest first. */
  async function backupsOf (name) {
    const text = await list(name)
    return [...text.matchAll(/#(\d+) (.+?) · /g)].map(([, id, cause]) => ({ id: Number(id), cause }))
  }

  async function openBackup (staff, name, id) {
    const menu = await staff.open(`/admin backups ${name}`, t('backups.gui.list.title-of', name))
    return menu.open(new RegExp(`^#${id} `), t('backups.gui.detail.title', name, id))
  }

  /** How many of the named swords from equip() a player has. */
  async function swords (name) {
    return JSON.stringify((await server.belongings(name)).Inventory).split('Old Friend').length - 1
  }

  async function newest (name, cause) {
    const label = new RegExp(`^${t(`backups.cause.${cause}`).pattern}$`)
    return until(async () => (await backupsOf(name)).find(backup => label.test(backup.cause)), { message: `a backup of ${name}: ${cause}` })
  }

  async function waits (name) { return appearsIn(t('commands.backups.waiting', ANY, ANY), await list(name)) }

  async function list (name) {
    const since = server.log.length
    await server.command(`admin backups ${name}`, t('commands.backups.header', name, ANY))
    await server.tick()
    return server.log.slice(since).map(entry => entry.text).join('\n')
  }
})
