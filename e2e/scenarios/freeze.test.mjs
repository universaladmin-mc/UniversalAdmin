import { ANY, assert, sleep, stays, suite, t, until } from '../lib/harness.mjs'

suite('freeze', ({ server, scenario }) => {
  scenario('a frozen player cannot move, use commands or be teleported, until unfrozen', async () => {
    const mod = await server.join('FreezeMod', { op: true })
    const guest = await server.join('FreezeGuest')
    await until(() => guest.bot.entity.onGround, { message: 'the guest to stand on the ground' })
    await assertMoves(guest)
    await guest.run('/help', /help/i)

    const since = guest.now()
    await mod.run('/freeze FreezeGuest please wait', t('moderation.result.freeze', 'FreezeGuest', 'please wait'))
    await guest.sees(t('moderation.enforcement.frozen', 'please wait'), { since })
    await guest.sees(t('moderation.freeze.title'), { since, position: 'title' })
    await guest.sees(t('moderation.freeze.subtitle'), { since, position: 'subtitle' })
    await assertStays(guest)

    await server.query('tp FreezeGuest 30 -60 30')
    await assertStays(guest)
    const commands = guest.now()
    guest.say('/help')
    await assertStays(guest)
    assert.ok(!guest.saw(/help/i, commands), 'a command still works while frozen')

    await mod.run('/unfreeze FreezeGuest', t('moderation.result.unfreeze', 'FreezeGuest'))
    await assertMoves(guest)
    await mod.run('/unfreeze FreezeGuest', t('moderation.action.not-frozen'))
  })

  scenario('the marker above a frozen player is for staff only and goes away with the freeze', async () => {
    const mod = await server.join('MarkerMod', { op: true })
    const guest = await server.join('MarkerGuest')
    const witness = await server.join('MarkerWitness')
    await server.query('tp MarkerWitness MarkerGuest')
    await server.query('tp MarkerMod MarkerGuest')
    const marker = t('moderation.freeze.marker', 'MarkerMod', ANY)
    await mod.run('/freeze MarkerGuest', t('moderation.result.freeze', 'MarkerGuest'))
    await until(() => mod.displays(marker), { message: 'staff to see the marker' })
    // The next line of the marker (it counts the seconds) would have reached the witness as well.
    await guest.sees(t('moderation.freeze.title'), { position: 'title' })
    assert.ok(!witness.displays(marker), 'a player without the permission sees the marker')
    assert.ok(!guest.displays(marker), 'the frozen player sees the marker')
    await mod.run('/unfreeze MarkerGuest', t('moderation.result.unfreeze', 'MarkerGuest'))
    await until(() => !mod.displays(marker), { message: 'the marker to go away' })
  })

  scenario('leaving does not help: still frozen after rejoining, and staff are told', async () => {
    const mod = await server.join('RejoinMod', { op: true })
    let guest = await server.join('RejoinGuest')
    await mod.run('/freeze RejoinGuest', t('moderation.result.freeze', 'RejoinGuest'))
    const left = mod.sees(t('moderation.enforcement.frozen-disconnect', 'RejoinGuest'))
    guest = await guest.rejoin()
    await left
    await guest.sees(t('moderation.freeze.title'), { since: 0, position: 'title' })
    await until(() => guest.bot.entity.onGround, { message: 'the guest to stand on the ground' })
    await assertStays(guest)
    await mod.run('/unfreeze RejoinGuest', t('moderation.result.unfreeze', 'RejoinGuest'))
    await assertMoves(guest)
  })

  scenario('a frozen player stays frozen across a restart, and can be unfrozen while offline', async () => {
    await server.join('RestartGuest')
    await server.command('freeze RestartGuest', t('moderation.result.freeze', 'RestartGuest'))
    await server.restart()
    let guest = await server.join('RestartGuest')
    await guest.sees(t('moderation.freeze.title'), { since: 0, position: 'title' })
    await until(() => guest.bot.entity.onGround, { message: 'the guest to stand on the ground' })
    await assertStays(guest)
    await guest.quit()
    await server.command('unfreeze RestartGuest', t('moderation.result.unfreeze', 'RestartGuest'))
    guest = await server.join('RestartGuest')
    await until(() => guest.bot.entity.onGround, { message: 'the guest to stand on the ground' })
    await assertMoves(guest)
  })

  scenario('a frozen player can neither drop, swap hands nor attack', async () => {
    const guest = await server.join('HandsGuest')
    await server.query('item replace entity HandsGuest hotbar.0 with minecraft:apple 10')
    await server.query('execute at HandsGuest run summon minecraft:cow ~1.5 ~ ~ {NoAI:1b,Tags:["target"]}')
    guest.bot.setQuickBarSlot(0)
    const cow = await until(() => Object.values(guest.bot.entities).find(entity => entity.name === 'cow'), { message: 'the cow' })
    const health = async () => parseFloat(await server.nbt('@e[tag=target,limit=1]', 'Health'))
    const full = await health()

    await server.command('freeze HandsGuest', t('moderation.result.freeze', 'HandsGuest'))
    guest.drop()
    guest.drop({ all: true })
    guest.swapHands()
    guest.bot.attack(cow)
    await server.tick()
    await server.tick()
    assert.equal(await server.droppedItems(), 0, 'something was dropped')
    assert.match(await server.nbt('HandsGuest', 'Inventory'), /apple", count: 10|count: 10, id: "minecraft:apple/)
    assert.equal(await server.nbt('HandsGuest', 'equipment.offhand'), null, 'the hands were swapped')
    assert.equal(await health(), full, 'the cow was hurt')

    // The same again, to know that it only failed because of the freeze.
    await server.command('unfreeze HandsGuest', t('moderation.result.unfreeze', 'HandsGuest'))
    guest.bot.attack(cow)
    await until(async () => await health() < full, { message: 'the cow to be hurt' })
    guest.swapHands()
    await until(async () => await server.nbt('HandsGuest', 'equipment.offhand') !== null, { message: 'the hands to be swapped' })
    guest.swapHands()
    guest.drop()
    await until(async () => await server.droppedItems() === 1, { message: 'the apple to be dropped' })
    await server.query('kill @e[type=!minecraft:player]')
  })

  for (const vehicle of ['oak_boat', 'horse']) {
    scenario(`a frozen player cannot ride (${vehicle})`, async () => {
      const name = `Rider_${vehicle}`
      const guest = await server.join(name)
      await server.query(`execute at ${name} run summon minecraft:${vehicle} ~1 ~ ~ {Tame:1b,Tags:["ride"]}`)
      const ride = await until(() => Object.values(guest.bot.entities).find(entity => entity.name === vehicle), { message: `the ${vehicle}` })
      const mount = async () => {
        guest.bot.activateEntity(ride)
        await until(() => riding(name), { message: `${name} to get on the ${vehicle}` })
      }
      await mount()

      // Freezing takes them down ...
      await server.command(`freeze ${name}`, t('moderation.result.freeze', name))
      await until(async () => !await riding(name), { message: 'the frozen player to be taken off' })
      // ... and they do not get back on, neither by themselves nor put there by a command.
      guest.bot.activateEntity(ride)
      await server.query(`ride ${name} mount @e[tag=ride,limit=1]`)
      await stays(async () => !await riding(name), { message: 'the frozen player to stay off' })

      await server.command(`unfreeze ${name}`, t('moderation.result.unfreeze', name))
      await mount()

      // Frozen while offline: Minecraft puts them back on what they rode when they join.
      await guest.quit()
      await server.command(`freeze ${name}`, t('moderation.result.freeze', name))
      await server.join(name)
      await stays(async () => !await riding(name), { message: 'the frozen player to stay off after rejoining' })
      await server.command(`unfreeze ${name}`, t('moderation.result.unfreeze', name))
      await server.query('kill @e[type=!minecraft:player]')
    })
  }

  async function riding (name) { return (await server.query(`execute as ${name} on vehicle run data get entity @s Pos`)).includes('entity data') }

  async function assertMoves (player) {
    const from = await server.position(player.name)
    await until(async () => {
      await player.walk(300)
      return distance(from, await server.position(player.name)) > 1
    }, { message: `${player.name} to be able to walk` })
  }

  async function assertStays (player) {
    const from = await server.position(player.name)
    await player.walk(800)
    await sleep(100)
    const to = await server.position(player.name)
    assert.ok(distance(from, to) < 0.3, `${player.name} moved from ${JSON.stringify(from)} to ${JSON.stringify(to)}`)
  }
})

function distance (a, b) {
  return Math.hypot(a.x - b.x, a.y - b.y, a.z - b.z)
}
