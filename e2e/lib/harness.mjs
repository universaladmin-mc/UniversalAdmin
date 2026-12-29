// What a scenario file imports: suite() starts a server for the file, scenario() is one test on it.

import { after, before, describe, test } from 'node:test'
import { isBefore } from './downloads.mjs'
import { DatabaseLine, DatabaseServer } from './database.mjs'
import { Server } from './server.mjs'
import { until } from './wait.mjs'

export { default as assert } from 'node:assert/strict'
export { ANY, appearsIn, de, equals, foreignTo, t } from './texts.mjs'
export { sleep, stays, until } from './wait.mjs'
export { Server } from './server.mjs'

const SCENARIO_TIMEOUT = 180_000 * Number(process.env.E2E_TIMEOUT_FACTOR ?? 1)

// The runner was killed without a chance to say so: end too, and with this process its servers.
const runner = Number(process.env.E2E_RUNNER)
setInterval(() => {
  try {
    process.kill(runner, 0)
  } catch {
    process.exit(1)
  }
}, 1_000).unref()

/**
 * A group of scenarios on one server, which starts before the first and always stops after the last.
 * Scenarios run in the order they are written; every player leaves at the end of each. What they
 * left behind in the database stays, so give the players of a scenario names of their own.
 *
 * @param {string} name also the folder below .server/run
 * @param {object} options see Server; `start: false` leaves starting it to the scenarios
 * @param {(context: {server: Server, scenario: Function}) => void} define
 */
export function suite (name, options, define) {
  if (typeof options === 'function') [options, define] = [{}, options]
  const { start = true, ...serverOptions } = options
  describe(name, () => {
    const server = new Server(name, serverOptions)
    before(async () => { if (start) await server.start() }, { timeout: 240_000 })
    after(() => server.stop(), { timeout: 120_000 })
    define({ server, scenario: scenariosOn([server]) })
  })
}

/** What a file defines its scenarios with; `servers` are looked at for mistakes in their logs after each. */
function scenariosOn (servers) {
  const scenario = (title, run) => test(title, { timeout: SCENARIO_TIMEOUT }, () => play(servers, run))

  /**
   * A scenario that fails because of a bug that is known and not fixed yet. It runs and is
   * reported, but does not fail the run - and says so once it passes, so the mark gets removed.
   * From the version `fixedIn` on it is a scenario like any other.
   */
  scenario.knownBug = (title, reason, run, { fixedIn } = {}) => fixedIn && !isBefore(process.env.E2E_PLUGIN_VERSION, fixedIn)
    ? scenario(title, run)
    : test(title, { timeout: SCENARIO_TIMEOUT }, async context => {
      try {
        await play(servers, run)
      } catch (error) {
        context.todo(`known bug: ${reason}`)
        context.diagnostic(`still there: ${error.message.split('\n\nServer log')[0]}`)
        return
      }
      context.diagnostic(`FIXED - use scenario() instead of scenario.knownBug(): ${reason}`)
      if (process.env.GITHUB_ACTIONS) console.log(`::warning::"${title}" passes now - remove its knownBug mark.`)
    })
  return scenario
}

/**
 * A group of scenarios on two servers in network mode, `lobby` and `survival`, that share one MySQL or MariaDB database
 * and nothing else: there is no proxy, so nobody can be moved from one to the other. The files are called network-*.
 *
 * @param {string} name also the name of the database and the beginning of the servers' folders
 * @param {object} options see Server, for both; `start: false` leaves starting them to the scenarios
 * @param {(context: {lobby: Server, survival: Server, database: DatabaseServer, scenario: Function}) => void} define
 *        `lobby.line` and `survival.line` are their ways to the database, see DatabaseLine
 */
export function network (name, options, define) {
  if (typeof options === 'function') [options, define] = [{}, options]
  const { start = true, config = {}, ...serverOptions } = options
  describe(name, () => {
    const database = new DatabaseServer(process.env.E2E_DATABASE)
    const schema = name.replaceAll('-', '_')
    const servers = ['lobby', 'survival'].map(which => {
      const server = new Server(`${name}-${which}`, { memory: 900, ...serverOptions, config: { ...config, 'network.enabled': true, 'network.server-name': which } })
      server.which = which
      server.line = new DatabaseLine(database)
      return server
    })
    const [lobby, survival] = servers
    before(async () => {
      await database.query(`DROP DATABASE IF EXISTS ${schema}; CREATE DATABASE ${schema} CHARACTER SET utf8mb4`)
      for (const server of servers) {
        await server.line.open()
        server.configure({
          'database.type': 'mysql',
          'database.host': '127.0.0.1',
          'database.port': server.line.port,
          'database.database': schema,
          'database.username': database.username,
          'database.password': database.password,
          'database.ssl': false,
          'database.pool-size': 4
        })
      }
      // One after the other: two at once would ask this machine for twice as much at the most expensive moment.
      if (start) for (const server of servers) await server.start()
    }, { timeout: 480_000 })
    after(async () => {
      for (const server of servers) await server.stop()
      for (const server of servers) await server.line.close()
    }, { timeout: 180_000 })
    define({ lobby, survival, database, schema, scenario: scenariosOn(servers) })
  })
}

/**
 * Joins and waits until the other server, where `mod` is, knows of it: the servers of a network tell each other who is
 * online every 5 seconds.
 */
export async function joinKnown (server, name, mod) {
  const player = await server.join(name)
  // Not compared with the text: an older version may answer in other words.
  const found = new RegExp(`${name}.*${server.which}`)
  await until(async () => {
    const since = mod.now()
    mod.say(`/admin find ${name}`)
    await mod.server.tick()
    return mod.saw(found, since)
  }, { timeout: 30_000, interval: 500, message: () => `${name} to be found on ${server.which}.\n${mod.transcript(0)}` })
  return player
}

async function play (servers, run) {
  const since = servers.map(server => server.log.length)
  let failure
  try {
    await run()
  } catch (error) {
    failure = error
    failure.message += servers.map((server, i) => `\n\nServer log (${server.folder}):\n${server.tail(since[i])}`).join('')
  }
  const problems = servers.flatMap(server => {
    server.players.forEach(player => player.leave())
    server.players.clear()
    return server.takeProblems()
  })
  if (failure) throw failure
  if (problems.length) throw new Error(`UniversalAdmin logged ${problems.length} problem(s):\n${problems.join('\n')}`)
}
