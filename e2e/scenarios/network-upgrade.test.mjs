import { DatabaseServer } from '../lib/database.mjs'
import { isBefore, release, releaseBefore } from '../lib/downloads.mjs'
import { ANY, assert, joinKnown, network, t, until } from '../lib/harness.mjs'

/** What the servers of the network ran before. */
const OLD = await releaseBefore(process.env.E2E_PLUGIN_VERSION)

// Before 2.5.0 the plugin did not find its own login methods and only got into a database that starts with the one from
// before MySQL 8, as MariaDB does. Nobody updates such a version on MySQL 8, whatever login their user has.
const skip = isBefore(OLD, '2.5.0') && await new DatabaseServer(process.env.E2E_DATABASE).isMySql8() && `${OLD} cannot log in to MySQL 8 - needs MariaDB`

// Nobody stops a whole network for an update: one server is updated while the other one still runs the old version on
// the same database. What the old version answers is compared with its effect, not with the texts of the new one.
network('network-upgrade', { start: false, existing: true, skip }, ({ lobby, survival, database, schema, scenario }) => {
  scenario(`both servers are in use with ${OLD}`, async () => {
    for (const server of [lobby, survival]) {
      server.install(await release(OLD))
      await server.start()
    }
    const mod = await lobby.join('OldMod', { op: true })
    const guest = await lobby.join('OldGuest')
    await mod.run('/warn OldGuest before the update', /OldGuest/)
    await mod.run('/mute OldGuest muted before', /OldGuest/)
    await mod.run('/admin notes OldGuest add noted before', /OldGuest/)
    await guest.run('/report OldMod reported before', /OldMod/)
    const banned = await joinKnown(survival, 'OldBanned', mod)
    await mod.run('/ban OldBanned banned before', /OldBanned/)
    assert.match(await banned.kicked(), /banned before/)
  })

  scenario('the first server is updated; the one that still runs the old version goes on', async () => {
    await lobby.stop()
    // The log of the old version is not what is tested.
    lobby.takeProblems()
    lobby.install(process.env.E2E_PLUGIN_JAR)
    // Players are on the other server meanwhile, and things happen there.
    const mod = await survival.join('MeanMod', { op: true })
    const guest = await survival.join('MeanGuest')
    const starting = lobby.start()
    for (let i = 0; i < 5; i++) await mod.run(`/warn MeanGuest while it starts ${i}`, /MeanGuest/)
    await starting
    await mod.run('/warn MeanGuest after it started', /MeanGuest/)
    await until(async () => (await warnings('MeanGuest')).length === 6, { message: 'all six warnings in the database' })
    assert.ok(guest.online)
  })

  // Both versions write what the other one has to understand.
  for (const [from, to, how] of [['lobby', 'survival', 'new to old'], ['survival', 'lobby', 'old to new']]) {
    scenario(`punishments with two versions, ${how}: ban, kick, mute, freeze, and taking them back`, async () => {
      const [here, there] = { lobby: [lobby, survival], survival: [survival, lobby] }[from]
      const [mod, other] = [await here.join(`Mod_${from}`, { op: true }), await there.join(`Mod_${to}`, { op: true })]
      const name = `Guest_${to}`
      let guest = await joinKnown(there, name, mod)
      await mod.run(`/kick ${name} kick text`, new RegExp(name))
      assert.match(await guest.kicked(), /kick text/)

      guest = await joinKnown(there, name, mod)
      await mod.run(`/mute ${name} mute text`, new RegExp(name))
      await guest.sees(/mute text/, { since: 0 })
      let since = other.now()
      guest.say('is anybody there')
      await there.query('say all quiet')
      await other.sees('all quiet', { since })
      assert.ok(!other.saw('is anybody there', since), 'the mute does not count')
      await mod.run(`/unmute ${name}`, new RegExp(name))
      await until(async () => {
        guest.say('and now')
        await there.tick()
        return other.saw('and now', since)
      }, { message: 'the mute to end' })

      since = guest.now()
      await mod.run(`/freeze ${name} freeze text`, new RegExp(name))
      await guest.sees(t('moderation.freeze.title'), { since, position: 'title' })
      await mod.run(`/unfreeze ${name}`, new RegExp(name))
      await until(async () => {
        const now = guest.now()
        guest.say('/help')
        await there.tick()
        return guest.saw(/help/i, now)
      }, { message: 'the freeze to end' })

      await mod.run(`/ban ${name} ban text`, new RegExp(name))
      assert.match(await guest.kicked(), /ban text/)
      for (const server of [lobby, survival]) assert.match((await server.tryJoin(name)).refused, /ban text/, server.which)
      await other.run(`/unban ${name}`, new RegExp(name))
      for (const server of [lobby, survival]) await (await server.join(name)).quit()
    })
  }

  scenario('what happened before the update counts on both', async () => {
    for (const server of [lobby, survival]) assert.match((await server.tryJoin('OldBanned')).refused, /banned before/, server.which)
    const mod = await lobby.join('NowMod', { op: true })
    const since = mod.now()
    await mod.run('/history OldGuest', /before the update/)
    await mod.sees(/muted before/, { since })
    await mod.run('/admin notes OldGuest', /noted before/)
    await mod.run('/admin reports open', t('commands.reports.entry', ANY, 'OldMod', 'OldGuest', 'reported before', ANY))
    // A report from the new version, dealt with on the old one.
    const guest = await lobby.join('NowGuest')
    const helper = await survival.join('NowHelper', { op: true })
    const before = helper.now()
    await guest.run('/report NowMod broke the bridge', t('reports.filed', 'NowMod'))
    const id = /#(\d+)/.exec(await helper.sees(/broke the bridge/, { since: before }))[1]
    const told = guest.now()
    await helper.run(`/admin reports resolve ${id} rebuilt`, new RegExp(id))
    // Only that they are told: 2.3 sends along whom the report is about, 2.4 what it says.
    await guest.sees(t('reports.notify.reporter-resolved', ANY), { since: told })
  })

  scenario('the second server follows, and everything is there', async () => {
    await survival.stop()
    survival.takeProblems()
    survival.install(process.env.E2E_PLUGIN_JAR)
    await survival.start()
    const mod = await survival.join('EndMod', { op: true })
    for (const server of [lobby, survival]) assert.match((await server.tryJoin('OldBanned')).refused, /banned before/, server.which)
    await mod.run('/unban OldBanned', t('moderation.result.unban', 'OldBanned', 1))
    await lobby.join('OldBanned')
    assert.equal((await warnings('MeanGuest')).length, 6)
  })

  async function warnings (name) {
    const rows = await database.query(`SELECT id FROM punishments WHERE type = 'WARN' AND target_last_known_name = '${name}'`, schema)
    return rows.filter(row => row.length)
  }
})
