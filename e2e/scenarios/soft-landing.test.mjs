import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

const GROUND = -60
/** A fall from here takes more hearts than anybody has. */
const HEIGHT = 40
const DIED = /hit the ground too hard|fell from a high place/

// Every scenario also falls a second time: only the fall that UniversalAdmin caused is soft.
suite('soft-landing', ({ server, scenario }) => {
  scenario('leaving staff mode in the air does no damage, the next fall does', async () => {
    const staff = await server.join('AirStaff', { op: true })
    await staff.enterStaffMode()
    await flyUp(staff, 100)
    await staff.run('/staff', t('moderation.result.staffmode-exit'))
    await landsUnhurt(staff)
    await nextFallKills(staff)
  })

  scenario('flight switched off by staff in the air does no damage, the next fall does', async () => {
    const guest = await server.join('AirGuest')
    await server.command('fly AirGuest', t('players.result.fly', 'AirGuest', ANY))
    await flyUp(guest, 120)
    await server.command('fly AirGuest', t('players.result.fly', 'AirGuest', ANY))
    await landsUnhurt(guest)
    await nextFallKills(guest)
  })

  scenario('leaving the server while flying in staff mode: the fall after coming back does no damage', async () => {
    let staff = await server.join('AwayStaff', { op: true })
    await staff.enterStaffMode()
    await flyUp(staff, 140)
    staff = await staff.rejoin()
    await landsUnhurt(staff)
    await nextFallKills(staff)
  })

  // The game's own /tp puts everybody "on the ground", wherever it leads, until their client says otherwise.
  scenario('the same if the server had them on the ground when they left', async () => {
    let staff = await server.join('ClaimStaff', { op: true })
    await staff.enterStaffMode()
    await flyUp(staff, 160)
    await until(async () => await server.nbt('ClaimStaff', 'OnGround') === '0b', { message: 'the answer to the teleport' })
    staff.bot.physicsEnabled = false
    staff.bot.entity.onGround = true
    await until(async () => await server.nbt('ClaimStaff', 'OnGround') === '1b', { message: 'the server to have them on the ground' })
    staff = await staff.rejoin()
    await landsUnhurt(staff)
    await nextFallKills(staff)
  })

  scenario('leaving the server in flight, but with the ground below their feet: no fall is soft', async () => {
    let staff = await server.join('LowStaff', { op: true })
    await staff.enterStaffMode()
    await flyUp(staff, 180, 0)
    staff = await staff.rejoin()
    await nextFallKills(staff)
  })

  /** Flies high above the ground, really: the server says so, too. */
  async function flyUp (player, x, height = HEIGHT) {
    const { bot, name } = player
    await until(async () => await server.nbt(name, 'abilities.mayfly') === '1b', { message: `${name} to be allowed to fly` })
    bot.physics.gravity = 0
    bot._client.write('abilities', { flags: 2 })
    await server.query(`tp ${name} ${x}.5 ${GROUND + height} ${x}.5`)
    await until(() => Math.abs(bot.entity.position.x - x) < 1, { message: `${name} to be up there` })
    await until(async () => await server.nbt(name, 'abilities.flying') === '1b', { message: `${name} to fly` })
  }

  async function landsUnhurt (player) {
    const since = server.log.length
    const { bot, name } = player
    assert.ok(bot.entity.position.y > GROUND + HEIGHT / 2, `${name} is not in the air: ${bot.entity.position}`)
    bot.physics.gravity = 0.08
    await until(() => bot.entity.position.y < GROUND + 1 && bot.entity.onGround, { message: () => `${name} to land, now at ${bot.entity.position}` })
    await server.tick()
    assert.ok(!server.log.slice(since).some(({ text }) => DIED.test(text)), `${name} died`)
    assert.equal(parseFloat(await server.nbt(name, 'Health')), 20)
  }

  async function nextFallKills (player) {
    const since = server.log.length
    await server.query(`execute at ${player.name} run tp ${player.name} ~ ${GROUND + HEIGHT} ~`)
    await server.logged(DIED, { since })
  }
})
