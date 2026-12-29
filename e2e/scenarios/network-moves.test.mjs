import { ANY, assert, network, sleep, t, until } from '../lib/harness.mjs'

const ROUNDS = 12

// A server writes down who joins and who leaves at the same moment, and every five seconds everybody it has. Whichever of
// them reaches the database last must not make somebody disappear who is there.
network('network-moves', ({ lobby, survival, database, schema, scenario }) => {
  for (const server of [lobby, survival]) server.line.uneven = 40

  scenario('whoever logs in again while still online is there for the other server', async () => {
    const mod = await lobby.join('AgainMod', { op: true })
    const lost = []
    for (let round = 1; round <= ROUNDS; round++) {
      await survival.join('AgainGuest')
      const guest = await survival.join('AgainGuest')
      await sleep(1_000)
      const since = mod.now()
      mod.say(`/kick AgainGuest round ${round}`)
      const answer = await mod.sees(new RegExp(`AgainGuest.*round ${round}\\b|no longer online`), { since })
      if (answer.includes('no longer online')) {
        lost.push(round)
        await guest.quit()
      }
      await until(() => guest.ended, { message: `AgainGuest to be kicked in round ${round}` })
    }
    assert.deepEqual(lost, [], `gone in ${lost.length} of ${ROUNDS} rounds`)
  })

  scenario('whoever changes servers is on the new one, however close the old one is to its next report', async () => {
    const mod = await lobby.join('MoveMod', { op: true })
    const servers = [lobby, survival]
    let guest = await lobby.join('MoveGuest')
    const lost = []
    for (let round = 1; round <= ROUNDS; round++) {
      const server = servers[round % 2]
      // As behind a proxy: the new server lets the player in before the old one notices that they left.
      const before = guest
      guest = await server.join('MoveGuest')
      await before.quit()
      await sleep(1_000)
      const [[at] = []] = await database.query(`SELECT server FROM ${schema}.ua_network_players WHERE name = 'MoveGuest'`)
      if (at !== server.which) lost.push(`${round}: ${at ?? 'nowhere'} instead of ${server.which}`)
    }
    assert.deepEqual(lost, [])
    await survival.join('MoveGuest')
    await mod.run('/kick MoveGuest enough moving', t('moderation.result.kick', 'MoveGuest', 'enough moving', ANY))
  })
})
