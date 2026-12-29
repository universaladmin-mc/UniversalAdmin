// Runs the end-to-end tests: npm --prefix e2e test [-- <file or scenario name> ...]
// See docs/development/testing.md.

import { mkdirSync, readdirSync, rmSync } from 'node:fs'
import { createRequire } from 'node:module'
import { basename, delimiter, join } from 'node:path'
import { run } from 'node:test'
import { spec } from 'node:test/reporters'
import { E2E, MINECRAFT_VERSION, RUN, pluginJar } from './lib/config.mjs'
import { startDatabase } from './lib/database.mjs'
import { fromPlugin, helperPlugin, paper, translators } from './lib/downloads.mjs'
import { findJdk, requiredJava } from './lib/java.mjs'

const started = Date.now()
/** Files that take longer than about a minute, so that the parts of E2E_PART end at about the same time. */
const MINUTES = {
  menus: 6, backups: 5.5, schedule: 3, 'staff-mode': 3, 'chat-protection': 3, 'staff-mode-upgrade': 3, ranks: 2.5, 'database-locked': 2.5, upgrade: 2
}

const filters = process.argv.slice(2)
const all = readdirSync(join(E2E, 'scenarios')).filter(name => name.endsWith('.test.mjs')).sort()
const nameOf = file => file.replace('.test.mjs', '')
/** With a MySQL or MariaDB database, most of them with two servers: these are a part of their own. */
const needsDatabase = file => /^(network|mysql)-/.test(file)
const isFile = filter => all.some(name => nameOf(name) === filter)
const wanted = filters.some(isFile) ? all.filter(name => filters.includes(nameOf(name))) : all
let files = part(wanted, process.env.E2E_PART)
const names = filters.filter(filter => !isFile(filter))

const jdk = findJdk(requiredJava(MINECRAFT_VERSION))
const jar = pluginJar()
const server = await paper(MINECRAFT_VERSION, jdk)
const { client, translated } = clientVersion(MINECRAFT_VERSION)
const plugins = translated ? await translators(MINECRAFT_VERSION) : []
const { languages, version } = fromPlugin(jdk, jar)
console.log(`${basename(jar)} (${version}) on ${basename(server.jar)}, Java ${jdk.major}, clients speak ${client}` +
  (translated ? ` (translated by ${plugins.map(plugin => basename(plugin, '.jar')).join(' and ')})` : ''))

rmSync(RUN, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 })
mkdirSync(RUN, { recursive: true })
Object.assign(process.env, {
  E2E_RUNNER: String(process.pid),
  E2E_JAVA: jdk.java,
  E2E_PAPER_JAR: server.jar,
  E2E_PAPER_REPOSITORY: server.repository,
  E2E_PLUGIN_JAR: jar,
  E2E_HELPER_JAR: helperPlugin(jdk, server.repository),
  E2E_EXTRA_PLUGINS: plugins.join(delimiter),
  E2E_LANG_DIR: languages,
  E2E_PLUGIN_VERSION: version,
  E2E_CLIENT_VERSION: client
})

if (files.some(needsDatabase)) {
  const database = await startDatabase()
  if (database) {
    process.env.E2E_DATABASE = database
  } else {
    console.log(`SKIPPED ${files.filter(needsDatabase).map(nameOf).join(', ')}: they need a MySQL or MariaDB database - see "A database" in e2e/README.md.`)
    files = files.filter(file => !needsDatabase(file))
    // Nothing else was asked for: that is not a success.
    if (!files.length) process.exit(1)
  }
}

const stop = new AbortController()
for (const signal of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
  process.on(signal, () => {
    process.exitCode = 1
    stop.abort()
  })
}

let failed = 0
let played = 0
let skipped = 0
// A file in which no name matches is reported as a passed test called like the file.
const count = event => { if (event.details?.type !== 'suite' && event.name !== event.file && !event.skip) played++; if (event.skip) skipped++ }
run({
  files: files.map(name => join(E2E, 'scenarios', name)),
  // One server at a time: each takes up to 1.5 GB.
  concurrency: 1,
  signal: stop.signal,
  ...(names.length && { testNamePatterns: names.map(name => new RegExp(name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'i')) })
})
  .on('test:pass', count)
  .on('test:fail', event => {
    count(event)
    if (!event.todo && !event.skip) failed++
  })
  .on('end', () => {
    // Otherwise a mistyped name would look like a success.
    if (!played) {
      console.log(skipped ? 'Nothing was played: see above why.' : `No scenario matches ${filters.join(', ')}. Files: ${all.map(nameOf).join(', ')}`)
      failed++
    }
    console.log(`${failed ? 'FAILED' : 'Passed'} after ${Math.round((Date.now() - started) / 1000)} s.`)
    if (failed) process.exitCode = 1
  })
  .compose(spec())
  .pipe(process.stdout)

/** "2/4" is the second of four parts that take about the same time: four machines share the work, a fifth has "database". */
function part (files, text) {
  if (!text) return files
  if (text === 'database') return files.filter(needsDatabase)
  files = files.filter(file => !needsDatabase(file))
  const [, number, total] = /^(\d+)\/(\d+)$/.exec(text) ?? []
  if (!(number >= 1 && +number <= +total)) throw new Error(`E2E_PART is "${text}" - expected e.g. 2/4 or database.`)
  const minutes = file => MINUTES[nameOf(file)] ?? 1
  const parts = Array.from({ length: +total }, () => ({ files: [], minutes: 0 }))
  for (const file of [...files].sort((a, b) => minutes(b) - minutes(a))) {
    const shortest = parts.reduce((least, other) => other.minutes < least.minutes ? other : least)
    shortest.files.push(file)
    shortest.minutes += minutes(file)
  }
  return parts[number - 1].files.sort()
}

/**
 * The version a client speaks to be let in: the server's, or another one with the same protocol. For a server
 * newer than any client the newest one, `translated` by plugins on the server.
 */
function clientVersion (version) {
  const require = createRequire(import.meta.url)
  const known = require('minecraft-data').versionsByMinecraftVersion.pc
  const supported = require('mineflayer').testedVersions
  const protocol = known[version]?.version
  const client = supported.includes(version)
    ? version
    : supported.find(candidate => protocol && known[candidate]?.version === protocol)
  return client ? { client, translated: false } : { client: supported.at(-1), translated: true }
}
