// One Paper server in its own folder below .server/run, driven through its console.

import { spawn } from 'node:child_process'
import { copyFileSync, cpSync, createWriteStream, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:net'
import { basename, delimiter, join } from 'node:path'
import { DatabaseSync } from 'node:sqlite'
import { parse, parseDocument } from 'yaml'
import { CACHE, MINECRAFT_VERSION, RUN } from './config.mjs'
import { ping } from './ping.mjs'
import { Player } from './player.mjs'
import { parseSnbt } from './snbt.mjs'
import { appearsIn } from './texts.mjs'
import { until } from './wait.mjs'

/** Lines Paper prints as "[12:34:56 INFO]: text"; anything else continues the entry before it (stack traces). */
const ENTRY = /^\[\d\d:\d\d:\d\d (\w+)\]: (.*)$/

/** Paper rewrites its own and every plugin's jar on their first start; kept, so only the first server of a run waits for it. */
const REMAPPED = join(CACHE, 'paper', MINECRAFT_VERSION, 'remapped')

/**
 * Left out of answers and error messages, because it comes in between at any time: ours, Paper's update check, and
 * Minecraft asking for Mojang's keys again. Both may not reach anybody, see start().
 */
const NOISE = [/^\[E2EHelper\]/, /^\[PaperVersionFetcher\]/, /^Failed to connect\n\s*com\.mojang\.authlib\./, /^Services are unavailable, /]
const isNoise = ({ text }) => NOISE.some(pattern => pattern.test(text))

const running = new Set()

// Whatever ends this process also ends its servers. The helper plugin covers the
// case where nothing here runs any more (kill -9, a closed terminal).
process.on('exit', () => running.forEach(server => server.kill()))
for (const signal of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
  process.on(signal, () => {
    running.forEach(server => server.kill())
    process.exit(1)
  })
}

export class Server {
  /**
   * @param {string} name the folder below .server/run; an older one of the same name is removed
   * @param {{config?: object | null, existing?: boolean, properties?: object, jar?: string}} options `config` are
   *        config.yml values by path ({'general.language': 'de_DE'}) or null for no plugin folder at all, `existing`
   *        is for a server that was running before and is updated, `properties` go into server.properties, `jar`
   *        replaces the tested jar, `memory` is how many megabytes Java may use
   */
  constructor (name, { config = {}, existing = false, properties = {}, jar = process.env.E2E_PLUGIN_JAR, memory = 1500 } = {}) {
    this.name = name
    this.memory = memory
    /** More options for Java, from the next start on. */
    this.flags = []
    this.folder = join(RUN, name)
    this.players = new Map()
    this.log = []
    this.allowed = []
    this.checked = 0
    this.marks = 0
    rmSync(this.folder, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 })
    mkdirSync(join(this.folder, 'plugins'), { recursive: true })
    mkdirSync(join(this.folder, 'tmp'))
    this.properties = {
      // Anybody could join as an operator: not reachable from other machines.
      'server-ip': '127.0.0.1',
      'online-mode': false,
      // On by default since Minecraft 26.4.
      'white-list': false,
      'enforce-secure-profile': false,
      'level-type': 'minecraft:flat',
      'generate-structures': false,
      'allow-nether': false,
      'spawn-protection': 0,
      'view-distance': 4,
      'simulation-distance': 4,
      difficulty: 'peaceful',
      gamemode: 'survival',
      'max-players': 20,
      'sync-chunk-writes': false,
      ...properties
    }
    this.write('eula.txt', 'eula=true\n')
    // Bots of one test come and go within seconds, all from the same address. Nothing spawns on its own:
    // a slime that kills somebody would be a different test every time.
    this.write('bukkit.yml', 'settings:\n  allow-end: false\n  connection-throttle: -1\nspawn-limits:\n' +
      ['monsters', 'animals', 'water-animals', 'water-ambient', 'water-underground-creature', 'axolotls', 'ambient']
        .map(kind => `  ${kind}: 0\n`).join(''))
    // Bots type faster than anybody who is not a spammer: no command counts as spam.
    this.write('spigot.yml', "settings:\n  restart-on-crash: false\ncommands:\n  spam-exclusions: ['']\n")
    if (config !== null) {
      // No statistics, no update checks; everything else is the plugin's own default.
      mkdirSync(join(this.folder, 'plugins', 'UniversalAdmin'))
      this.write('plugins/UniversalAdmin/config.yml',
        'telemetry:\n  enabled: false\nupdate:\n  check-for-updates: false\n  auto-download: false\n')
      // With a config.yml it looks like an updated server, where new things that change the game stay switched off.
      if (!existing) this.configure({ 'chat.protection.enabled': true })
      this.configure(config)
    }
    this.install(jar)
    copyFileSync(process.env.E2E_HELPER_JAR, join(this.folder, 'plugins', 'E2EHelper.jar'))
    for (const plugin of (process.env.E2E_EXTRA_PLUGINS ?? '').split(delimiter).filter(Boolean)) {
      copyFileSync(plugin, join(this.folder, 'plugins', basename(plugin)))
    }
    if (existsSync(REMAPPED)) cpSync(REMAPPED, join(this.folder, 'plugins', '.paper-remapped'), { recursive: true })
  }

  // --- Files -----------------------------------------------------------------

  write (path, content) { writeFileSync(join(this.folder, path), content) }

  read (path) { return readFileSync(join(this.folder, path), 'utf8') }

  exists (path) { return existsSync(join(this.folder, path)) }

  /** Puts `jar` in place of the UniversalAdmin jar; the server must be stopped. */
  install (jar) { copyFileSync(jar, join(this.folder, 'plugins', 'UniversalAdmin.jar')) }

  /** The value at `path` in config.yml as it is on the disk now. */
  config (path) {
    return path.split('.').reduce((node, key) => node?.[key], parse(this.read('plugins/UniversalAdmin/config.yml')))
  }

  /** Writes values into config.yml by hand, as a server owner would with an editor. */
  configure (values) {
    const file = 'plugins/UniversalAdmin/config.yml'
    const document = parseDocument(this.read(file))
    for (const [path, value] of Object.entries(values)) document.setIn(path.split('.'), value)
    this.write(file, document.toString())
  }

  /** What `query` finds in an SQLite file, by default the plugin's database - also while the server runs. */
  readDatabase (query, path = 'plugins/UniversalAdmin/data.db') {
    const database = new DatabaseSync(join(this.folder, path), { readOnly: true })
    try {
      return query(database)
    } finally {
      database.close()
    }
  }

  /**
   * Holds the database of the plugin the way another program would (a backup, a database browser): nothing can be
   * written until `release()`. SQLite lets others go on reading, but the plugin has one connection - as soon as
   * something wants to write, everybody waits behind it.
   */
  lockDatabase () {
    const database = new DatabaseSync(join(this.folder, 'plugins', 'UniversalAdmin', 'data.db'), { timeout: 10_000 })
    database.exec('BEGIN EXCLUSIVE')
    return {
      release () {
        if (!database.isOpen) return
        database.exec('ROLLBACK')
        database.close()
      }
    }
  }

  // --- Running ---------------------------------------------------------------

  async start () {
    // A second one in the same folder would leave the first behind, and nothing would stop it any more.
    if (this.process) throw new Error(`${this.name} is running already`)
    this.port = await freePort()
    this.write('server.properties',
      Object.entries({ ...this.properties, 'server-port': this.port }).map(([key, value]) => `${key}=${value}\n`).join(''))
    const file = createWriteStream(join(this.folder, 'console.log'), { flags: 'a' })
    this.process = spawn(process.env.E2E_JAVA, [
      '-Xms512M', `-Xmx${this.memory}M`, '-XX:+UseG1GC', '-Dterminal.jline=false', '-Dterminal.ansi=false',
      '-Duser.language=en', '-Duser.country=US', '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-Dstderr.encoding=UTF-8',
      // Nothing leaves the machine, whatever the configuration says: this proxy does not exist.
      '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9', '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9',
      // Mojang's library does not care about the proxy. The last one is for 26.x, the others for 1.21.x.
      ...['session', 'services', 'profiles', 'discovery'].map(service => `-Dminecraft.api.${service}.host=http://127.0.0.1:9`),
      // SQLite unpacks its library there and complains about one that another server still uses.
      `-Djava.io.tmpdir=${join(this.folder, 'tmp')}`,
      `-De2e.runner=${process.pid}`, `-DbundlerRepoDir=${process.env.E2E_PAPER_REPOSITORY}`,
      ...this.flags, '-jar', process.env.E2E_PAPER_JAR, '--nogui'
    ], { cwd: this.folder, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true })
    running.add(this)
    this.exited = new Promise(resolve => this.process.once('exit', code => {
      running.delete(this)
      this.process = null
      file.end()
      resolve(code)
    }))
    this.process.stdin.on('error', () => {})
    for (const stream of [this.process.stdout, this.process.stderr]) {
      let rest = ''
      stream.setEncoding('utf8')
      stream.on('data', chunk => {
        file.write(chunk)
        const lines = (rest + chunk).split(/\r?\n/)
        rest = lines.pop()
        lines.forEach(line => this.#append(line))
      })
    }
    const since = this.log.length
    await until(() => {
      if (!this.process) throw new Error('the server ended while starting')
      return this.log.slice(since).some(entry => /^Done \(/.test(entry.text))
    }, { timeout: 180_000, message: () => `${this.name} to start\n${this.tail()}` })
    return this
  }

  async stop () {
    if (!this.process) return
    this.players.forEach(player => player.leave())
    this.console('stop')
    const timeout = setTimeout(() => this.kill(), 60_000)
    await this.exited
    clearTimeout(timeout)
    if (this.exists('plugins/.paper-remapped/index.json')) {
      cpSync(join(this.folder, 'plugins', '.paper-remapped'), REMAPPED, { recursive: true })
    }
  }

  async restart () {
    await this.stop()
    await this.start()
  }

  kill () { this.process?.kill('SIGKILL') }

  #append (line) {
    const [, level, text] = ENTRY.exec(line) ?? []
    if (level) this.log.push({ level, text })
    else if (this.log.length && line.trim()) this.log.at(-1).text += '\n' + line
    else if (line.trim()) this.log.push({ level: 'INFO', text: line })
  }

  // --- Console ---------------------------------------------------------------

  /** Types a console command and does not wait for anything. */
  console (command) { this.process.stdin.write(command + '\n') }

  /** Runs a console command and waits until `reply` is in the log. Returns that log entry's text. */
  async command (command, reply, { timeout } = {}) {
    const since = this.log.length
    this.console(command)
    return this.logged(reply, { since, timeout })
  }

  /** Waits for a log entry with `expected` in it, by default one that is new since the call. */
  async logged (expected, { since = this.log.length, timeout = 10_000 } = {}) {
    const entry = await until(() => this.log.slice(since).find(({ text }) => appearsIn(expected, text)),
      { timeout, message: () => `"${expected}" in the server log. New lines:\n${this.tail(since)}` })
    return entry.text
  }

  /** Runs a vanilla command (one that answers at once) and returns everything it printed. */
  async query (command) {
    const since = this.log.length
    this.console(command)
    await this.#mark()
    return this.log.slice(since).filter(entry => !isNoise(entry)).map(entry => entry.text).join('\n')
  }

  /** Waits until the server has done at least one whole tick from now on. */
  async tick () {
    // Console input is read once per tick, so the second mark is from a later one than the first.
    await this.#mark()
    await this.#mark()
  }

  async #mark () {
    const mark = `[E2EHelper] mark ${++this.marks}.`
    const since = this.log.length
    this.console(`e2e mark ${this.marks}.`)
    await this.logged(mark, { since, timeout: 30_000 })
  }

  /** An online player's data as text, e.g. nbt('Guest', 'Health'), or null if there is none (or no such player). */
  async nbt (player, path) {
    const answer = await this.query(`data get entity ${player} ${path}`)
    const found = /has the following entity data: ([\s\S]*)$/.exec(answer)
    return found ? found[1] : null
  }

  /** Items that are easy to get wrong: worn, damaged, enchanted, named, full of other items, in the off hand. Returns belongings(). */
  async equip (name) {
    await this.query(`item replace entity ${name} hotbar.0 with minecraft:diamond_sword[minecraft:damage=17,minecraft:enchantments={"minecraft:sharpness":5},minecraft:custom_name={text:"Old Friend",color:"gold"}]`)
    await this.query(`item replace entity ${name} hotbar.8 with minecraft:torch 63`)
    await this.query(`item replace entity ${name} inventory.0 with minecraft:shulker_box[minecraft:container=[{slot:4,item:{id:"minecraft:emerald",count:33}}]]`)
    await this.query(`item replace entity ${name} inventory.26 with minecraft:written_book[minecraft:written_book_content={title:"Diary",author:"Somebody",pages:["Day one"]}]`)
    await this.query(`item replace entity ${name} armor.head with minecraft:golden_helmet[minecraft:damage=3]`)
    await this.query(`item replace entity ${name} armor.feet with minecraft:leather_boots[minecraft:dyed_color=1908001]`)
    await this.query(`item replace entity ${name} weapon.offhand with minecraft:shield`)
    await this.query(`xp set ${name} 12 levels`)
    await this.query(`xp set ${name} 5 points`)
    const now = await this.belongings(name)
    for (const item of ['Old Friend', 'emerald', 'Diary', 'golden_helmet', 'shield']) {
      if (!JSON.stringify(now).includes(item)) throw new Error(`${item} was not given: ${JSON.stringify(now)}`)
    }
    return now
  }

  /**
   * Everything somebody owns, down to the last item component: inventory, what is worn, experience and game
   * mode, by path. To compare with assert.deepEqual().
   */
  async belongings (player) {
    const found = {}
    for (const path of ['Inventory', 'equipment', 'EnderItems', 'XpLevel', 'XpP', 'playerGameType', 'abilities.mayfly']) {
      const value = await this.nbt(player, path)
      found[path] = value && parseSnbt(value)
    }
    return found
  }

  /** How many of an item there are at all: on every online player and lying around. */
  async countItems (id) {
    const answer = await this.query(`execute as @a run clear @s ${id} 0`)
    let count = 0
    for (const [, found] of answer.matchAll(/Found (\d+) matching item/g)) count += Number(found)
    const lying = await this.query(`execute as @e[type=minecraft:item,nbt={Item:{id:"${id}"}}] run data get entity @s Item.count`)
    for (const [, found] of lying.matchAll(/entity data: (\d+)/g)) count += Number(found)
    return count
  }

  /** How many item entities lie around in the loaded world. */
  async droppedItems () {
    return Number(/count: (\d+)/i.exec(await this.query('execute if entity @e[type=minecraft:item]'))?.[1] ?? 0)
  }

  /** Where the server thinks a player is. */
  async position (player) {
    const [x, y, z] = (await this.nbt(player, 'Pos')).match(/-?[\d.]+(?:E-?\d+)?/g).map(Number)
    return { x, y, z }
  }

  tail (since = Math.max(0, this.log.length - 40)) {
    return this.log.slice(since).filter(entry => !isNoise(entry)).slice(-40)
      .map(({ level, text }) => `    ${level}: ${text.replaceAll('\n', '\n      ')}`).join('\n')
  }

  // --- Players ---------------------------------------------------------------

  /**
   * Connects a client and waits until it is in the world.
   *
   * @param {string} name
   * @param {{op?: boolean, permissions?: string[], language?: string, takeOver?: boolean}} options `permissions`
   *        without the leading "universaladmin." (as in the documentation), `language` as the game sends it (de_de),
   *        `takeOver` joins while the last client of that name is still connected, like a second login does
   */
  async join (name, options = {}) {
    const player = await this.tryJoin(name, options)
    if (player.refused) throw new Error(`${name} could not join: ${player.refused}`)
    return player
  }

  /** Like join(), but a refusal is an answer, not an error: see Player#refused. */
  async tryJoin (name, { op = false, permissions = [], language = 'en_us', takeOver = false } = {}) {
    if (op) await this.query(`op ${name}`)
    for (const node of permissions) await this.permission(name, node, true)
    if (!takeOver) this.players.get(name)?.leave()
    const player = new Player(this, name, { language })
    this.players.set(name, player)
    await player.connected()
    return player
  }

  /** Gives or takes one permission, like a permission plugin would. */
  async permission (name, node, value) {
    await this.query(`e2e permission ${name} ${/^(minecraft|bukkit|universaladmin)\./.test(node) ? node : `universaladmin.${node}`} ${value}`)
  }

  /** What the server list of a game shows about this server: see ping(). */
  async ping () { return ping(this.port) }

  // --- Errors ----------------------------------------------------------------

  /** An error UniversalAdmin is supposed to log in this scenario. */
  allowError (pattern) { this.allowed.push(pattern) }

  /** What UniversalAdmin did wrong according to the log since the last call. */
  takeProblems () {
    const fresh = this.log.slice(this.checked)
    this.checked = this.log.length
    return fresh.filter(entry => isProblem(entry) && !this.allowed.some(pattern => appearsIn(pattern, entry.text)))
      .map(({ level, text }) => `${level}: ${text.split('\n').slice(0, 25).join('\n')}`)
  }
}

/** Written by Paper with whoever asked in its stack trace: there is no Mojang here to look anybody up, see start(). */
const NO_MOJANG = /^Couldn't look up profile properties/

function isProblem ({ level, text }) {
  if (NO_MOJANG.test(text)) return false
  if (text.includes('[missing: ') || text.includes('Missing localization key')) return true
  const ours = /UniversalAdmin|dev\.universaladmin/.test(text)
  const trace = /\n\s+at |Exception|NoSuchMethodError|NoClassDefFoundError/.test(text)
  return ours && (level === 'ERROR' || level === 'FATAL' || trace)
}

export async function freePort () {
  const probe = createServer()
  await new Promise((resolve, reject) => probe.once('error', reject).listen(0, '127.0.0.1', resolve))
  const { port } = probe.address()
  await new Promise(resolve => probe.close(resolve))
  return port
}

