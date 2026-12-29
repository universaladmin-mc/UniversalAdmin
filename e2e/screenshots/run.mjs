// Takes the pictures of the gallery: node screenshots/run.mjs --jar <UniversalAdmin.jar>, see README.md.

import { mkdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { parseArgs } from 'node:util'

const { values: options } = parseArgs({
  options: {
    jar: { type: 'string' },
    out: { type: 'string', default: '.server/screenshots' },
    only: { type: 'string', multiple: true, default: [] },
    launcher: { type: 'string', default: process.env.E2E_LAUNCHER ?? (process.env.APPDATA ? join(process.env.APPDATA, 'PrismLauncher') : undefined) },
    minecraft: { type: 'string', default: '26.3' },
    paper: { type: 'string' }
  }
})
if (!options.launcher) throw new Error('Name the folder of your launcher with --launcher.')
// Before anything of the test library is loaded: it reads both once.
process.env.E2E_MINECRAFT_VERSION = options.minecraft
if (options.jar) process.env.E2E_JAR = resolve(options.jar)

const { prepare } = await import('./environment.mjs')
const { StageServer } = await import('./server.mjs')
const { Client } = await import('./client.mjs')
const { RUN } = await import('../lib/config.mjs')
const { CONFIG, PROPERTIES, VIEWER, fill, populate, welcome } = await import('./content.mjs')
const { take } = await import('./shots.mjs')

const out = resolve(options.out)
mkdirSync(out, { recursive: true })
const { jdk, jar, files } = await prepare({ launcher: options.launcher, paperJar: options.paper })
console.log(`${jar}, Minecraft ${options.minecraft}`)
const server = new StageServer('screenshots', files.packets, { config: CONFIG, properties: PROPERTIES })
let client
let failed = []
try {
  console.log('Some weeks of a small server ...')
  await server.start()
  await fill(server)
  await server.start()
  await populate(server)
  client = new Client(jdk, files, join(RUN, 'screenshots-client'), { username: VIEWER, port: server.port })
  await client.start()
  await welcome(server)
  await client.settled()
  console.log(`Pictures in ${out}:`)
  failed = await take(server, client, out, options.only)
} finally {
  await client?.stop()
  await server.stop()
}
process.exit(failed.length ? 1 : 0)
