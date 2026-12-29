import { isDeepStrictEqual } from 'node:util'
import { assert, stays, suite, t, until } from '../lib/harness.mjs'

const ENTERED = t('moderation.result.staffmode-enter')
const LEFT = t('moderation.result.staffmode-exit')
const RECOVERED = t('moderation.enforcement.staffmode-recovered')

suite('staff-mode', ({ server, scenario }) => {
  scenario('staff mode swaps the inventory for the tools and gives everything back exactly', async () => {
    const staff = await server.join('Staff', { op: true })
    const guest = await server.join('StaffGuest')
    const before = await equip('Staff')
    await staff.run('/staff', ENTERED)
    await until(() => tools(staff).length === 9, { message: 'the nine tools' })
    assert.ok(!(await server.nbt('Staff', 'Inventory')).includes('diamond_sword'), 'the own items are still there')
    assert.equal(await server.nbt('Staff', 'equipment.head.id'), null)
    await until(() => !guest.lists('Staff'), { message: 'staff mode to vanish the player' })
    await staff.run('/staff', LEFT)
    await assertBelongings('Staff', before)
    await until(() => guest.lists('Staff'), { message: 'the player to be visible again' })
  })

  scenario('tools can neither be dropped nor moved, and the world stays untouched', async () => {
    const staff = await server.join('ToolStaff', { op: true })
    await staff.run('/staff', ENTERED)
    await until(() => tools(staff).length === 9, { message: 'the nine tools' })
    const kit = await server.nbt('ToolStaff', 'Inventory')
    staff.bot.setQuickBarSlot(1)
    await staff.bot.tossStack(staff.bot.inventory.slots[36 + 5]).catch(() => {})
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
    const before = await equip('QuitStaff')
    await staff.run('/staff', ENTERED)
    staff = await staff.rejoin()
    await staff.sees(RECOVERED, { since: 0 })
    await assertBelongings('QuitStaff', before)
    await assertHurts('QuitStaff')
  })

  scenario('losing the connection right after the command loses nothing either', async () => {
    let staff = await server.join('FastStaff', { op: true })
    const before = await equip('FastStaff')
    for (let round = 0; round < 5; round++) {
      staff.say('/staff')
      if (round % 2) await server.tick()
      staff = await staff.rejoin()
      // Restored a moment after joining.
      await until(async () => isDeepStrictEqual(await server.belongings('FastStaff'), before),
        { message: `everything to be back (round ${round + 1})` })
    }
  })

  scenario('dying in staff mode loses nothing', async () => {
    const staff = await server.join('DeadStaff', { op: true })
    const before = await equip('DeadStaff')
    await staff.run('/staff', ENTERED)
    await until(() => tools(staff).length === 9, { message: 'the nine tools' })
    await die(staff)
    await staff.run('/staff', LEFT)
    await assertBelongings('DeadStaff', before)
  })

  scenario.knownBug('dying in staff mode does not scatter the tools',
    'nothing handles the death of a player in staff mode: the nine tools drop as normal items (nether star, anvil, ender chest ...)',
    async () => {
      const staff = await server.join('ScatterStaff', { op: true })
      await server.query('kill @e[type=minecraft:item]')
      await staff.run('/staff', ENTERED)
      await until(() => tools(staff).length === 9, { message: 'the nine tools' })
      await die(staff)
      assert.equal(await server.droppedItems(), 0, 'tools are lying on the ground')
    })

  scenario('a restart in staff mode loses nothing', async () => {
    let staff = await server.join('RestartStaff', { op: true })
    const before = await equip('RestartStaff')
    await staff.run('/staff', ENTERED)
    await server.restart()
    staff = await server.join('RestartStaff')
    await staff.sees(RECOVERED, { since: 0 })
    await assertBelongings('RestartStaff', before)
  })

  scenario('a crash in staff mode loses nothing', async () => {
    let staff = await server.join('CrashStaff', { op: true })
    const before = await equip('CrashStaff')
    await staff.run('/staff', ENTERED)
    await until(() => tools(staff).length === 9, { message: 'the nine tools' })
    await server.query('save-all flush')
    server.kill()
    await server.exited
    await server.start()
    staff = await server.join('CrashStaff')
    await staff.sees(RECOVERED, { since: 0 })
    await assertBelongings('CrashStaff', before)
  })

  scenario.knownBug('who was vanished before staff mode is still vanished afterwards',
    'StaffModeService.restoreFromSnapshot() ends vanish without asking whether it was on before',
    async () => {
      const guest = await server.join('BeforeGuest')
      const staff = await server.join('BeforeStaff', { op: true })
      await staff.run('/vanish', t('moderation.result.vanish-on'))
      await until(() => !guest.lists('BeforeStaff'), { message: 'the player to vanish' })
      await staff.run('/staff', ENTERED)
      await staff.run('/staff', LEFT)
      await stays(() => !guest.lists('BeforeStaff'), { message: 'the player to stay vanished' })
    })

  scenario.knownBug('godmode from before staff mode is still on afterwards',
    'StaffModeService.restoreFromSnapshot() ends godmode without asking whether it was on before',
    async () => {
      const staff = await server.join('GodStaff', { op: true })
      await staff.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
      await staff.run('/staff', ENTERED)
      await staff.run('/staff', LEFT)
      assert.equal(await server.nbt('GodStaff', 'Invulnerable'), '1b')
    })

  /** Items that are easy to get wrong: worn, damaged, enchanted, named, full of other items, in the off hand. */
  async function equip (name) {
    await server.query(`item replace entity ${name} hotbar.0 with minecraft:diamond_sword[minecraft:damage=17,minecraft:enchantments={"minecraft:sharpness":5},minecraft:custom_name={text:"Old Friend",color:"gold"}]`)
    await server.query(`item replace entity ${name} hotbar.8 with minecraft:torch 63`)
    await server.query(`item replace entity ${name} inventory.0 with minecraft:shulker_box[minecraft:container=[{slot:4,item:{id:"minecraft:emerald",count:33}}]]`)
    await server.query(`item replace entity ${name} inventory.26 with minecraft:written_book[minecraft:written_book_content={title:"Diary",author:"Somebody",pages:["Day one"]}]`)
    await server.query(`item replace entity ${name} armor.head with minecraft:golden_helmet[minecraft:damage=3]`)
    await server.query(`item replace entity ${name} armor.feet with minecraft:leather_boots[minecraft:dyed_color=1908001]`)
    await server.query(`item replace entity ${name} weapon.offhand with minecraft:shield`)
    await server.query(`xp set ${name} 12 levels`)
    await server.query(`xp set ${name} 5 points`)
    const now = await server.belongings(name)
    for (const item of ['Old Friend', 'emerald', 'Diary', 'golden_helmet', 'shield']) {
      assert.ok(JSON.stringify(now).includes(item), `${item} was not given: ${JSON.stringify(now)}`)
    }
    return now
  }

  async function assertBelongings (name, before) { assert.deepEqual(await server.belongings(name), before) }

  async function assertHurts (name) {
    await until(async () => (await server.query(`damage ${name} 1 minecraft:generic`)).includes('Applied'), { message: `${name} to be hurt` })
  }

  function tools (staff) { return staff.bot.inventory.slots.slice(36, 45).filter(item => item?.customName) }

  async function die (player) {
    const died = new Promise(resolve => player.bot.once('death', resolve))
    const spawned = new Promise(resolve => player.bot.once('spawn', resolve))
    await server.query(`kill ${player.name}`)
    await died
    await spawned
  }
})
