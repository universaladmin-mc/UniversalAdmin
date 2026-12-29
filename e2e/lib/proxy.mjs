// The plugins for Velocity and BungeeCord, as far as they work without a
// proxy: their built jars log in to the database and check players there.

import { execFile } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readdirSync, writeFileSync } from 'node:fs'
import { delimiter, join } from 'node:path'
import { promisify } from 'node:util'
import { E2E, ROOT, RUN } from './config.mjs'

/** What a proxy brings along and the plugins do not. The Paper server has the same libraries. */
const FROM_THE_PROXY = /^(adventure-(api|key|text-minimessage|text-serializer-(legacy|plain))|examination-(api|string)|option|slf4j-api|snakeyaml)-\d/

export class ProxyPlugin {
  /** @param {'velocity' | 'bungee'} proxy */
  constructor (proxy) {
    this.proxy = proxy
    this.jar = join(ROOT, 'proxy', proxy, 'build', 'libs', `universaladmin-${proxy}-${process.env.E2E_PLUGIN_VERSION}.jar`)
    this.missing = !existsSync(this.jar) && `needs universaladmin-${proxy}-${process.env.E2E_PLUGIN_VERSION}.jar - run ./gradlew shadowJar`
  }

  /**
   * Starts it once, with this `database` section in its config.yml.
   *
   * @param {object} database
   * @param {string[]} players names
   * @returns {Promise<{log: string[], warnings: string[], players: Record<string, string>}>} `players` says "welcome", or
   *          why they are refused
   */
  async check (database, players) {
    const folder = join(RUN, `proxy-${this.proxy}`)
    mkdirSync(folder, { recursive: true })
    writeFileSync(join(folder, 'config.yml'), JSON.stringify({ database, 'update-check': { enabled: false } }))
    const libraries = readdirSync(join(process.env.E2E_PAPER_REPOSITORY, 'libraries'), { recursive: true, withFileTypes: true })
      .filter(file => FROM_THE_PROXY.test(file.name)).map(file => join(file.parentPath, file.name))
    const { stdout } = await promisify(execFile)(process.env.E2E_JAVA, [
      '-Dstdout.encoding=UTF-8', '--class-path', [this.jar, ...libraries].join(delimiter),
      join(E2E, 'lib', 'proxy', 'ProxyLogin.java'), folder, ...players.map(name => `${offlineId(name)}:${name}`)
    ], { encoding: 'utf8', windowsHide: true, timeout: 90_000 })
    const lines = stdout.split(/\r?\n/).filter(Boolean).map(line => line.split('\t'))
    const about = who => lines.filter(([subject]) => subject === who).map(([, text]) => text)
    return { log: about('log'), warnings: about('warning'), players: Object.fromEntries(players.map(name => [name, about(name)[0]])) }
  }
}

/** The id a server in offline mode gives this name. */
function offlineId (name) {
  const hash = createHash('md5').update(`OfflinePlayer:${name}`).digest()
  hash[6] = hash[6] & 0x0f | 0x30
  hash[8] = hash[8] & 0x3f | 0x80
  return hash.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
}
