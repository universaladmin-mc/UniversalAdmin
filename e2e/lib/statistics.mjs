// The real server for the usage statistics, nicki41-telemetry, with an empty database on this machine:
// server.flags = statistics.flags once it runs.

import { existsSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { spawnWhileThisRuns } from './database.mjs'
import { freePort } from './server.mjs'
import { Sites } from './sites.mjs'
import { until } from './wait.mjs'

const HOST = 'telemetry.0nicki.de'

/** Its folder, from E2E_TELEMETRY: it is a project of its own. */
const PROJECT = process.env.E2E_TELEMETRY && resolve(process.env.INIT_CWD ?? process.cwd(), process.env.E2E_TELEMETRY)

/** Why it cannot be started here, or false. */
export const missing = !PROJECT
  ? 'needs nicki41-telemetry, see E2E_TELEMETRY in docs/development/testing.md'
  : !existsSync(join(PROJECT, 'dist', 'server.js')) && `${PROJECT} is not built: npm ci && npm run build`

export class Statistics extends Sites {
  constructor () {
    super('statistics', { [HOST]: (request, response) => this.#pass(request, response) })
    /** What the server sent and what it got back: {at, agent, body, status}. */
    this.heartbeats = []
  }

  async start () {
    const port = await freePort()
    this.address = `http://127.0.0.1:${port}`
    this.process = spawnWhileThisRuns(process.execPath, [join(PROJECT, 'dist', 'server.js')], {
      HOST: '127.0.0.1', PORT: String(port), DATA_DIR: this.folder, DATABASE_PATH: join(this.folder, 'statistics.sqlite'), TELEMETRY_ENABLED: 'true'
    })
    await until(async () => (await fetch(`${this.address}/api/health`)).ok, { timeout: 30_000, message: 'nicki41-telemetry to start' })
    await super.start()
  }

  stop () {
    super.stop()
    this.process?.stdin.end()
  }

  /** Whether the server so much as looked for it. */
  get wasContacted () { return this.wanted.includes(HOST) }

  /** The public numbers, of all plugins together or of one. */
  async numbers (plugin) {
    return (await fetch(`${this.address}/v1/stats${plugin ? `?plugin=${plugin}` : ''}`)).json()
  }

  async #pass (request, response) {
    const chunks = []
    for await (const chunk of request) chunks.push(chunk)
    const body = Buffer.concat(chunks)
    const answer = await fetch(this.address + request.url,
      { method: request.method, headers: { 'Content-Type': request.headers['content-type'] }, body })
    this.heartbeats.push({ at: Date.now(), agent: request.headers['user-agent'], body: JSON.parse(body), status: answer.status })
    response.writeHead(answer.status).end()
  }
}
