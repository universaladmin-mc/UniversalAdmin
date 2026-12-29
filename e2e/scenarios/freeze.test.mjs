import { ANY, assert, sleep, suite, t, until } from '../lib/harness.mjs'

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
