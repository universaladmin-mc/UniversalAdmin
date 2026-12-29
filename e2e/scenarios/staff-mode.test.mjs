import { isDeepStrictEqual } from 'node:util'
import { assert, sleep, stays, suite, t, until } from '../lib/harness.mjs'

const ENTERED = t('moderation.result.staffmode-enter')
const LEFT = t('moderation.result.staffmode-exit')
const RECOVERED = t('moderation.enforcement.staffmode-recovered')

suite('staff-mode', ({ server, scenario }) => {
  scenario('staff mode swaps the inventory for the tools and gives everything back exactly', async () => {
    const staff = await server.join('Staff', { op: true })
    const guest = await server.join('StaffGuest')
    const before = await server.equip('Staff')
    await enter(staff)
    assert.ok(!(await server.nbt('Staff', 'Inventory')).includes('diamond_sword'), 'the own items are still there')
    assert.equal(await server.nbt('Staff', 'equipment.head.id'), null)
    await until(() => !guest.lists('Staff'), { message: 'staff mode to vanish the player' })
    await staff.run('/staff', LEFT)
    await assertBelongings('Staff', before)
    await until(() => guest.lists('Staff'), { message: 'the player to be visible again' })
  })

  scenario('tools can neither be dropped nor moved, and the world stays untouched', async () => {
    const staff = await server.join('ToolStaff', { op: true })
    await enter(staff)
    const kit = await server.nbt('ToolStaff', 'Inventory')
    staff.bot.setQuickBarSlot(1)
    staff.drop()
    staff.drop({ all: true })
    staff.swapHands()
    await staff.bot.clickWindow(36 + 6, 0, 0).catch(() => {})
    await server.query('give ToolStaff minecraft:dirt 3')
    await server.query('clear ToolStaff minecraft:dirt')
    await server.tick()
    assert.equal(await server.nbt('ToolStaff', 'Inventory'), kit)
    assert.equal(await server.droppedItems(), 0, 'something was dropped')
    await staff.run('/staff', LEFT)
    assert.equal(await server.nbt('ToolStaff', 'Inventory'), '[]')
  })

  scenario('leaving the server in staff mode loses nothing', async () => {
    let staff = await server.join('QuitStaff', { op: true })
    const guest = await server.join('QuitGuest')
    const before = await server.equip('QuitStaff')
    await enter(staff)
    staff = await staff.rejoin()
    await assertBelongings('QuitStaff', before)
    await assertHurts('QuitStaff')
    await until(() => guest.lists('QuitStaff'), { message: 'the player to be visible again' })
    await enter(staff)
    await staff.run('/staff', LEFT)
    await assertBelongings('QuitStaff', before)
  })

  scenario('losing the connection right after the command loses nothing either', async () => {
    let staff = await server.join('FastStaff', { op: true })
    const before = await server.equip('FastStaff')
    for (let round = 0; round < 8; round++) {
      staff.say('/staff')
      for (let tick = 0; tick < round % 4; tick++) await server.tick()
      staff = await staff.rejoin()
      // Could still be on its way back from the database.
      await until(async () => isDeepStrictEqual(await server.belongings('FastStaff'), before),
        { message: `everything to be back (round ${round + 1})` })
    }
    await stays(async () => isDeepStrictEqual(await server.belongings('FastStaff'), before), { message: 'everything to stay' })
  })

  scenario('dropping and picking up right around the command neither loses nor doubles an item', async () => {
    const staff = await server.join('BusyStaff', { op: true })
    await server.query('kill @e[type=minecraft:item]')
    await server.query('item replace entity BusyStaff hotbar.0 with minecraft:emerald 40')
    staff.bot.setQuickBarSlot(0)
    const drop = () => staff.drop()
    const pickUp = () => server.console('execute at BusyStaff run summon minecraft:item ~ ~ ~ {Item:{id:"minecraft:emerald",count:3}}')
    let expected = 40
    for (const [before, after] of [[drop, drop], [pickUp, pickUp], [drop, pickUp], [pickUp, drop], [drop, () => {}], [() => {}, drop]]) {
      expected += [before, after].filter(action => action === pickUp).length * 3
      const since = staff.now()
      before()
      staff.say('/staff')
      after()
      await until(() => [ENTERED, t('moderation.action.staffmode-busy')].some(text => staff.saw(text, since)), { message: 'an answer to /staff' })
      if (staff.saw(ENTERED, since)) {
        await until(() => tools(staff).length === 9, { message: 'the nine tools' })
        await staff.run('/staff', LEFT)
      }
      await server.tick()
      assert.equal(await server.countItems('minecraft:emerald'), expected, `${before.name || 'nothing'} before, ${after.name || 'nothing'} after`)
    }
    await server.query('kill @e[type=minecraft:item]')
  })

  scenario('typing the command twice at once is one switch', async () => {
    const staff = await server.join('DoubleStaff', { op: true })
    const before = await server.equip('DoubleStaff')
    for (let round = 0; round < 3; round++) {
      const since = staff.now()
      staff.say('/staff')
      staff.say('/staff')
      await staff.sees(ENTERED, { since })
      await server.tick()
      await server.tick()
      if (tools(staff).length) await staff.run('/staff', LEFT)
      await assertBelongings('DoubleStaff', before)
    }
  })

  scenario('dying in staff mode loses nothing and drops nothing', async () => {
    const staff = await server.join('DeadStaff', { op: true })
    const before = await server.equip('DeadStaff')
    await server.query('kill @e[type=minecraft:item]')
    await enter(staff)
    await staff.die()
    assert.equal(await server.droppedItems(), 0, 'tools are lying on the ground')
    assert.match(await server.query('execute if entity @e[type=minecraft:experience_orb]'), /failed/i, 'experience is lying on the ground')
    await until(() => tools(staff).length === 9, { message: 'the nine tools to be there again' })
    assert.equal(await server.nbt('DeadStaff', 'Invulnerable'), '1b', 'can be hurt since the respawn')
    await staff.run('/staff', LEFT)
    await assertBelongings('DeadStaff', before)
    await assertHurts('DeadStaff')
  })

  scenario('leaving on the death screen in staff mode loses nothing', async () => {
    let staff = await server.join('GraveStaff', { op: true })
    const before = await server.equip('GraveStaff')
    await enter(staff)
    staff.bot.respawn = () => {}
    await staff.die({ respawn: false })
    staff = await staff.rejoin()
    await until(async () => parseFloat(await server.nbt('GraveStaff', 'Health')) > 0, { message: 'the player to be alive again' })
    await assertBelongings('GraveStaff', before)
  })

  scenario('stopping the server in staff mode loses nothing', async () => {
    let staff = await server.join('RestartStaff', { op: true })
    const before = await server.equip('RestartStaff')
    await enter(staff)
    // Without leaving first: the server disconnects everybody while it stops.
    server.players.delete('RestartStaff')
    await server.restart()
    staff = await server.join('RestartStaff')
    await assertBelongings('RestartStaff', before)
    await enter(staff)
    await staff.run('/staff', LEFT)
    await assertBelongings('RestartStaff', before)
  })

  scenario('a crash in staff mode loses nothing', async () => {
    let staff = await server.join('CrashStaff', { op: true })
    const before = await server.equip('CrashStaff')
    await enter(staff)
    await server.query('save-all flush')
    server.kill()
    await server.exited
    await server.start()
    staff = await server.join('CrashStaff')
    await staff.sees(RECOVERED, { since: 0 })
    await assertBelongings('CrashStaff', before)
    await assertHurts('CrashStaff')
  })

  scenario('the action bar and the tools mean whoever the crosshair is on, not somebody behind them', async () => {
    const staff = await server.join('AimStaff', { op: true })
    const near = await server.join('AimNear')
    await server.join('AimFar')
    await enter(staff)
    // Out of reach of an ordinary click, and exactly in line with the shoulder of the near one.
    await server.query('tp AimNear 40.5 -60 46.5')
    await server.query('tp AimFar 41.25 -60 58.5')
    await aim(-2.39, 3)
    await names('AimNear')
    await clicks(t('moderation.result.freeze', 'AimNear'))
    await clicks(t('moderation.result.unfreeze', 'AimNear'))

    await aim(-2.39, 0)
    await names('AimNear')
    near.bot.setControlState('sneak', true)
    // Over their head now.
    await names('AimFar')
    near.bot.setControlState('sneak', false)
    await names('AimNear')

    await server.query('fill 36 -60 43 45 -55 43 minecraft:stone')
    await names('AimNear')
    await clicks(t('moderation.result.freeze', 'AimNear'))
    await clicks(t('moderation.result.unfreeze', 'AimNear'))
    await server.query('fill 36 -60 43 45 -55 43 minecraft:air')

    await server.query('tp AimNear 46.5 -60 46.5')
    await names('AimFar')
    await clicks(t('moderation.result.freeze', 'AimFar'))
    await clicks(t('moderation.result.unfreeze', 'AimFar'))
    await aim(180, 0)
    await staff.sees(t('moderation.gui.staffmode.actionbar.no-target'), { position: 'actionbar' })
    await staff.run('/staff', LEFT)

    async function aim (yaw, pitch) { await server.query(`tp AimStaff 40.5 -60 40.5 ${yaw} ${pitch}`) }

    async function names (name) {
      await staff.sees(t('moderation.gui.staffmode.actionbar.target', name), { position: 'actionbar' })
    }

    async function clicks (expected) {
      // Two clicks within a quarter of a second are one.
      await sleep(300)
      const since = staff.now()
      staff.bot.setQuickBarSlot(1)
      staff.bot.activateItem()
      await staff.sees(expected, { since })
    }
  })

  scenario('vanish and godmode from before staff mode are still on afterwards', async () => {
    const guest = await server.join('BeforeGuest')
    const staff = await server.join('BeforeStaff', { op: true })
    await staff.run('/vanish', t('moderation.result.vanish-on'))
    await staff.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    await until(() => !guest.lists('BeforeStaff'), { message: 'the player to vanish' })
    await enter(staff)
    await staff.run('/staff', LEFT)
    await stays(() => !guest.lists('BeforeStaff'), { message: 'the player to stay vanished' })
    assert.equal(await server.nbt('BeforeStaff', 'Invulnerable'), '1b')
    await staff.run('/vanish', t('moderation.result.vanish-off'))
    await staff.run('/god', t('moderation.result.godmode', t('moderation.gui.status.off')))
  })

  async function enter (staff) {
    await staff.run('/staff', ENTERED)
    await until(() => tools(staff).length === 9, { message: 'the nine tools' })
  }

  async function assertBelongings (name, before) { assert.deepEqual(await server.belongings(name), before) }

  async function assertHurts (name) {
    await until(async () => (await server.query(`damage ${name} 1 minecraft:generic`)).includes('Applied'), { message: `${name} to be hurt` })
  }

  function tools (staff) { return staff.bot.inventory.slots.slice(36, 45).filter(item => item?.customName) }
})
