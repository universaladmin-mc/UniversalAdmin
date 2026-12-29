import { assert, suite, t, until } from '../lib/harness.mjs'

// The editor shows a player's inventory like their own screen: 9-35 storage, 36-44 hotbar, 46-50 helmet to
// off hand; the ender chest is in 9-35. The staff member's own inventory follows from 54 on.
const OWN_STORAGE = 54
const OWN_HOTBAR = 81

suite('inventories', ({ server, scenario }) => {
  scenario('staff can take items out of an inventory and put some in, and the player has the result at once', async () => {
    const staff = await server.join('InvStaff', { op: true })
    await server.join('InvGuest')
    await server.query('item replace entity InvGuest hotbar.0 with minecraft:diamond 12')
    await server.query('item replace entity InvGuest armor.head with minecraft:golden_helmet[minecraft:damage=9]')
    await server.query('item replace entity InvStaff hotbar.0 with minecraft:emerald 5')
    const menu = await staff.open('/invsee InvGuest', t('players.gui.inventory.title', 'InvGuest'))
    await until(() => slotOf(staff, 36)?.name === 'diamond', { message: () => `the diamonds in the editor. ${menu}` })

    await menu.clickSlot(36, { shift: true })
    await until(async () => await has('InvStaff', 'minecraft:diamond') === 12, { message: 'the staff member to have the diamonds' })
    assert.equal(await has('InvGuest', 'minecraft:diamond'), 0)

    await menu.clickSlot(OWN_HOTBAR)
    await menu.clickSlot(20)
    await until(async () => await has('InvGuest', 'minecraft:emerald') === 5, { message: 'the player to have the emeralds' })
    assert.equal(await has('InvStaff', 'minecraft:emerald'), 0)

    // The helmet's slot, and the player's own moves while it is open.
    await menu.clickSlot(46)
    await menu.clickSlot(22)
    await until(async () => await server.nbt('InvGuest', 'equipment.head') === null, { message: 'the helmet to be off' })
    assert.match(await server.nbt('InvGuest', 'Inventory'), /golden_helmet/)
    await server.query('give InvGuest minecraft:apple 3')
    await until(() => staff.bot.currentWindow.slots.slice(9, 45).some(item => item?.name === 'apple'), { message: 'the apples in the editor' })

    const since = staff.now()
    await menu.close()
    await staff.sees(/.+/, { since })
    await menu.close()
    for (const [item, count] of [['diamond', 12], ['emerald', 5], ['golden_helmet', 1], ['apple', 3]]) {
      assert.equal(await server.countItems(`minecraft:${item}`), count, item)
    }
  })

  for (const [kind, command, title] of [['inventory', 'invsee', 'players.gui.inventory.title'], ['ender chest', 'endersee', 'players.gui.enderchest.title']]) {
    scenario(`both editing the ${kind} at the same moment neither loses nor doubles an item`, async () => {
      const suffix = command
      const staff = await server.join(`Busy_${suffix}`, { op: true })
      const guest = await server.join(`Owner_${suffix}`)
      await cleanFloor()
      await server.query(`tp @a 40.5 -60 40.5`)
      await server.query('fill 37 -60 37 44 -57 44 minecraft:barrier outline')
      for (const slot of ['hotbar.0', 'hotbar.4', 'inventory.3', 'inventory.20', 'weapon.offhand']) {
        await server.query(`item replace entity ${guest.name} ${slot} with minecraft:emerald 40`)
      }
      for (const slot of ['hotbar.1', 'inventory.5']) await server.query(`item replace entity ${staff.name} ${slot} with minecraft:emerald 50`)
      if (command === 'endersee') {
        for (const slot of [0, 7, 13]) await server.query(`item replace entity ${guest.name} enderchest.${slot} with minecraft:emerald 30`)
        await server.query('setblock 41 -60 41 minecraft:ender_chest')
        const chest = await until(() => {
          const found = guest.bot.blockAt(guest.bot.entity.position.clone().set(41, -60, 41))
          return found?.name === 'ender_chest' && found
        }, { message: 'the ender chest' })
        await guest.bot.activateBlock(chest)
        await until(() => guest.menu.isOpen && guest.menu.filled, { message: 'the ender chest to open' })
      }
      const all = await total(guest.name)
      const menu = await staff.open(`/${command} ${guest.name}`, t(title, guest.name))

      const random = numbers(command === 'invsee' ? 7 : 11)
      const steps = []
      for (let round = 0; round < 80; round++) {
        // Both in the same moment, in either order, without waiting for an answer.
        const actions = [staffAction(menu, random), guestAction(guest, command, random)]
        if (random(2)) actions.reverse()
        if (random(3) === 0) actions.push(staffAction(menu, random))
        steps.push(actions.map(([label]) => label).join(' + '))
        for (const [, act] of actions) await act()
        await server.tick()
        await server.tick()
        assert.equal(await total(guest.name), all, `after round ${round + 1}, the last ones: ${steps.slice(-4).join('; ')}`)
      }
      await menu.close()
      await server.tick()
      assert.equal(await total(guest.name), all, 'after closing the editor')
      assert.ok(new Set(steps).size > 20)
    })
  }

  scenario('leaving while somebody edits the inventory loses nothing', async () => {
    await cleanFloor()
    const staff = await server.join('LastStaff', { op: true })
    let guest = await server.join('LastGuest')
    await server.query('item replace entity LastGuest hotbar.0 with minecraft:diamond 30')
    await server.query('item replace entity LastStaff hotbar.0 with minecraft:emerald 8')
    const menu = await staff.open('/invsee LastGuest', t('players.gui.inventory.title', 'LastGuest'))
    await until(() => slotOf(staff, 36)?.name === 'diamond', { message: 'the diamonds in the editor' })
    const since = staff.now()
    await menu.clickSlot(OWN_HOTBAR)
    await menu.clickSlot(12, { hurry: true })
    guest.leave()
    await staff.sees(t('players.gui.inventory.target-left', 'LastGuest'), { since })
    assert.ok(!menu.isOpen, 'the editor is still open')
    guest = await guest.rejoin()
    assert.equal(await server.countItems('minecraft:diamond'), 30)
    assert.equal(await server.countItems('minecraft:emerald'), 8)
  })

  scenario('without the permission to edit, nothing can be taken or put in', async () => {
    await cleanFloor()
    const helper = await server.join('ViewHelper', { permissions: ['players.view', 'players.inventory.view'] })
    await server.join('ViewGuest')
    await server.query('item replace entity ViewGuest hotbar.0 with minecraft:diamond 30')
    await server.query('item replace entity ViewHelper hotbar.0 with minecraft:dirt 8')
    const menu = await helper.open('/invsee ViewGuest', t('players.gui.inventory.title-view-only', 'ViewGuest'))
    await until(() => slotOf(helper, 36)?.name === 'diamond', { message: 'the diamonds on the page' })
    const before = [await server.belongings('ViewGuest'), await server.belongings('ViewHelper')]
    for (const options of [{}, { shift: true }, { mode: 4 }, { mode: 2 }]) {
      await menu.clickSlot(36, options)
      await menu.clickSlot(OWN_HOTBAR, options)
      await menu.clickSlot(12, options)
    }
    await server.tick()
    await menu.close()
    await server.tick()
    assert.deepEqual([await server.belongings('ViewGuest'), await server.belongings('ViewHelper')], before)
    assert.equal(await server.droppedItems(), 0)
  })

  /** The scenarios before leave things lying around. */
  async function cleanFloor () { await server.query('kill @e[type=minecraft:item]') }

  function slotOf (player, slot) { return player.bot.currentWindow?.slots[slot] }

  async function has (name, id) {
    return Number(/Found (\d+)/.exec(await server.query(`clear ${name} ${id} 0`))?.[1] ?? 0)
  }

  /** Every emerald there is, the owner's ender chest included. */
  async function total (owner) {
    const chest = await server.nbt(owner, 'EnderItems')
    let count = await server.countItems('minecraft:emerald')
    for (const [, first, second] of (chest ?? '').matchAll(/id: "minecraft:emerald", count: (\d+)|count: (\d+), id: "minecraft:emerald"/g)) count += Number(first ?? second)
    return count
  }
})

/** What a staff member may do in the open editor: take, put in, pick up and put down, throw away. */
function staffAction (menu, random) {
  const theirs = 9 + random(27)
  const own = random(2) ? OWN_HOTBAR + random(9) : OWN_STORAGE + random(27)
  const hurry = true
  switch (random(6)) {
    case 0: return [`staff shift-clicks ${theirs}`, () => menu.clickSlot(theirs, { shift: true, hurry })]
    case 1: return [`staff shift-clicks own ${own}`, () => menu.clickSlot(own, { shift: true, hurry })]
    case 2: return [`staff clicks ${theirs}`, () => menu.clickSlot(theirs, { hurry })]
    case 3: return [`staff right-clicks ${theirs}`, () => menu.clickSlot(theirs, { right: true, hurry })]
    case 4: return [`staff clicks own ${own}`, () => menu.clickSlot(own, { hurry })]
    default: return [`staff throws ${theirs}`, () => menu.clickSlot(theirs, { mode: 4, right: Boolean(random(2)), hurry })]
  }
}

/** What the owner does at the same time: in their own inventory, or in their open ender chest. */
function guestAction (guest, command, random) {
  if (command === 'endersee') {
    // 0-26 the ender chest, 27-62 the own inventory.
    const slot = random(2) ? random(27) : 27 + random(36)
    switch (random(4)) {
      case 0: return [`owner shift-clicks ${slot}`, () => guest.menu.clickSlot(slot, { shift: true, hurry: true })]
      case 1: return [`owner right-clicks ${slot}`, () => guest.menu.clickSlot(slot, { right: true, hurry: true })]
      case 2: return [`owner throws ${slot}`, () => guest.menu.clickSlot(slot, { mode: 4, hurry: true })]
      default: return [`owner clicks ${slot}`, () => guest.menu.clickSlot(slot, { hurry: true })]
    }
  }
  const slot = 9 + random(36)
  switch (random(6)) {
    case 0: return ['owner drops one', () => { guest.bot.setQuickBarSlot(random(9)); guest.drop() }]
    case 1: return ['owner drops all', () => { guest.bot.setQuickBarSlot(random(9)); guest.drop({ all: true }) }]
    case 2: return ['owner swaps hands', () => guest.swapHands()]
    case 3: return [`owner shift-clicks ${slot}`, () => guest.clickInventory(slot, { mode: 1 })]
    case 4: return [`owner right-clicks ${slot}`, () => guest.clickInventory(slot, { right: true })]
    default: return [`owner clicks ${slot}`, () => guest.clickInventory(slot)]
  }
}

/** The same "random" numbers in every run: random(n) is 0 to n - 1. */
function numbers (seed) {
  let state = seed
  return below => {
    state = (Math.imul(state, 1103515245) + 12345) & 0x7fffffff
    return (state >> 8) % below
  }
}
