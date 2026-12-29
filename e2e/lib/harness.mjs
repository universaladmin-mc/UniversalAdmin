// What a scenario file imports: suite() starts a server for the file, scenario() is one test on it.

import { after, before, describe, test } from 'node:test'
import { Server } from './server.mjs'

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

    /** `times`: how many times the usual limit it may take. */
    const scenario = (title, run, { times = 1 } = {}) => test(title, { timeout: times * SCENARIO_TIMEOUT }, () => play(server, run))

    /**
     * A scenario that fails because of a bug that is known and not fixed yet. It runs and is
     * reported, but does not fail the run - and says so once it passes, so the mark gets removed.
     * From the version `fixedIn` on it is a scenario like any other.
     */
    scenario.knownBug = (title, reason, run, { fixedIn } = {}) => fixedIn && !isBefore(process.env.E2E_PLUGIN_VERSION, fixedIn)
      ? scenario(title, run)
      : test(title, { timeout: SCENARIO_TIMEOUT }, async context => {
        try {
          await play(server, run)
        } catch (error) {
          context.todo(`known bug: ${reason}`)
          context.diagnostic(`still there: ${error.message.split('\n\nServer log')[0]}`)
          return
        }
        context.diagnostic(`FIXED - use scenario() instead of scenario.knownBug(): ${reason}`)
        if (process.env.GITHUB_ACTIONS) console.log(`::warning::"${title}" passes now - remove its knownBug mark.`)
      })

    define({ server, scenario })
  })
}

/** Whether a version like 2.1.0 or 2.2.0-SNAPSHOT comes before another one; what follows the numbers does not count. */
function isBefore (version, other) {
  const [a, b] = [version, other].map(text => /^\d+(?:\.\d+)*/.exec(text)[0].split('.').map(Number))
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    if ((a[i] ?? 0) !== (b[i] ?? 0)) return (a[i] ?? 0) < (b[i] ?? 0)
  }
  return false
}

async function play (server, run) {
  const since = server.log.length
  let failure
  try {
    await run()
  } catch (error) {
    failure = error
    failure.message += `\n\nServer log (${server.folder}):\n${server.tail(since)}`
  }
  server.players.forEach(player => player.leave())
  server.players.clear()
  const problems = server.takeProblems()
  if (failure) throw failure
  if (problems.length) throw new Error(`UniversalAdmin logged ${problems.length} problem(s):\n${problems.join('\n')}`)
}
