import { assert, stays, suite, t, until } from '../lib/harness.mjs'

// Somebody logs in again while the first client is still connected - after a crashed game, for example. The
// second login is checked before the server throws the first client out, so anything kept per player and
// cleared when they leave is easily cleared for the new session as well.
suite('second-login', ({ server, scenario }) => {
  scenario('a frozen player who logs in a second time is still frozen', async () => {
    const mod = await server.join('FrozenMod', { op: true })
    const first = await server.join('Frozen')
    await mod.run('/freeze Frozen', t('moderation.result.freeze', 'Frozen'))
    const second = await takeOver(first)
    await second.sees(t('moderation.freeze.title'), { since: 0, position: 'title' })
    await until(() => second.bot.entity.onGround, { message: 'the player to stand on the ground' })
    const from = await server.position('Frozen')
    await second.walk(1_000)
    const to = await server.position('Frozen')
    assert.ok(Math.hypot(to.x - from.x, to.z - from.z) < 0.3, `moved from ${JSON.stringify(from)} to ${JSON.stringify(to)}`)
    await mod.run('/unfreeze Frozen', t('moderation.result.unfreeze', 'Frozen'))
  })

  scenario('a vanished player who logs in a second time is still vanished', async () => {
    const guest = await server.join('VanishGuest')
    const first = await server.join('Vanished', { op: true })
    await first.run('/vanish', t('moderation.result.vanish-on'))
    await until(() => !guest.lists('Vanished'), { message: 'the player to vanish' })
    const since = guest.now()
    const second = await takeOver(first)
    await server.query('tp VanishGuest Vanished')
    await stays(() => !guest.lists('Vanished') && !guest.entity('Vanished'), { message: 'the player to stay vanished' })
    assert.ok(!guest.saw('Vanished', since), `the guest was told: ${guest.transcript(since)}`)
    await second.run('/vanish', t('moderation.result.vanish-off'))
    await until(() => guest.lists('Vanished') && guest.entity('Vanished'), { message: 'the player to be visible again' })
  })

  scenario('godmode is still on after a second login, and one command switches it off', async () => {
    const first = await server.join('Godlike', { op: true })
    await first.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    const second = await takeOver(first)
    assert.equal(await server.nbt('Godlike', 'Invulnerable'), '1b')
    await second.run('/god', t('moderation.result.godmode', t('moderation.gui.status.off')))
    assert.equal(await server.nbt('Godlike', 'Invulnerable'), '0b')
  })

  scenario('a second login in staff mode gives the inventory back, once', async () => {
    const first = await server.join('Moderator', { op: true })
    const guest = await server.join('StaffGuest')
    await server.query('item replace entity Moderator hotbar.3 with minecraft:emerald 21')
    await server.query('item replace entity Moderator weapon.offhand with minecraft:shield')
    await server.query('xp set Moderator 7 levels')
    const before = await server.belongings('Moderator')
    await first.run('/staff', t('moderation.result.staffmode-enter'))
    await until(() => !guest.lists('Moderator'), { message: 'staff mode to vanish the player' })

    const second = await takeOver(first)
    await until(async () => await server.nbt('Moderator', 'XpLevel') === '7', { message: 'the experience to be back' })
    assert.deepEqual(await server.belongings('Moderator'), before)
    await until(() => guest.lists('Moderator'), { message: 'the player to be visible again' })
    assert.equal(await server.nbt('Moderator', 'Invulnerable'), '0b')

    await second.run('/staff', t('moderation.result.staffmode-enter'))
    await second.run('/staff', t('moderation.result.staffmode-exit'))
    assert.deepEqual(await server.belongings('Moderator'), before)
    assert.equal(await server.countItems('minecraft:emerald'), 21)
  })

  scenario('a second login right after entering staff mode loses nothing', async () => {
    let player = await server.join('Hasty', { op: true })
    await server.query('item replace entity Hasty hotbar.3 with minecraft:diamond 21')
    const before = await server.belongings('Hasty')
    for (let round = 0; round < 4; round++) {
      player.say('/staff')
      for (let tick = 0; tick < round; tick++) await server.tick()
      player = await takeOver(player)
      await until(async () => await server.countItems('minecraft:diamond') === 21, { message: `the diamonds to be back (round ${round + 1})` })
      assert.deepEqual(await server.belongings('Hasty'), before)
    }
  })

  async function takeOver (first) {
    const second = await server.join(first.name, { takeOver: true })
    // By the server: this side never hung up.
    await first.kicked()
    return second
  }
})
