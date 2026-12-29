// The server the pictures are taken on: like the ones of the tests, in a normal world, with the stage plugin.

import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFileSync, cpSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:net'
import { join } from 'node:path'
import { parseDocument } from 'yaml'
import { CACHE, E2E } from '../lib/config.mjs'
import { Server } from '../lib/server.mjs'
import { sleep } from '../lib/wait.mjs'
import { Extra } from './extras.mjs'

const FIRST_PORT = 25900
const LAST_PORT = 25919

export class StageServer extends Server {
  #port

  /**
   * @param packets the packet numbers of the client's version, for the other players
   * @param {{core?: boolean}} options `core` is false for a server without UniversalAdmin
   */
  constructor (name, packets, { properties = {}, config = {}, core = true, ...options } = {}) {
    super(name, {
      ...options,
      config: core ? {} : null,
      properties: {
        'level-type': 'minecraft:normal',
        'view-distance': 12,
        'simulation-distance': 5,
        'network-compression-threshold': -1,
        difficulty: 'normal',
        'max-players': 100,
        motd: 'Oakhaven',
        ...properties
      }
    })
    this.packets = packets
    if (core) {
      // All of it, as on a new server. With only a few settings in it the plugin would take this for a server that has
      // been updated, and leave off what is new.
      copyFileSync(process.env.E2E_DEFAULT_CONFIG, join(this.folder, 'plugins', 'UniversalAdmin', 'config.yml'))
      this.configure({ 'telemetry.enabled': false, 'update.check-for-updates': false, 'update.auto-download': false, ...config })
    } else {
      rmSync(join(this.folder, 'plugins', 'UniversalAdmin.jar'))
    }
    // What plugins of others would download at their first start; this server cannot.
    if (existsSync(process.env.E2E_LIBRARIES)) cpSync(process.env.E2E_LIBRARIES, join(this.folder, 'libraries'), { recursive: true })
    // Cut out of one of the pictures.
    copyFileSync(join(E2E, 'screenshots', 'server-icon.png'), join(this.folder, 'server-icon.png'))
    copyFileSync(process.env.E2E_STAGE_JAR, join(this.folder, 'plugins', 'E2EStage.jar'))
    // The heap the server class asks for is made for the tests; this one is read last and wins.
    // Dates are written with their time zone: that of whoever takes the pictures is nobody's business.
    process.env._JAVA_OPTIONS = '-Xmx1200M -Duser.timezone=UTC'
  }

  // The base class picks any free port; here it is always one of ours.
  get port () { return this.#port }
  set port (ignored) {}

  async start () {
    this.#port = await freePort()
    return super.start()
  }

  folderFor (path) { mkdirSync(join(this.folder, path), { recursive: true }) }

  /** Changes values in the YAML file of another plugin; keys with a dot in them are given as arrays. */
  edit (path, values) {
    const document = parseDocument(this.read(path))
    for (const [key, value] of values) document.setIn([key].flat().length > 1 ? key : [key].flat()[0].split('.'), value)
    this.write(path, document.toString())
  }

  /** Another player, and what content.mjs of the gallery expects of one. */
  async join (name, { op = false } = {}) {
    if (op) await this.query(`op ${name}`)
    this.players.get(name)?.leave()
    const extra = new Extra(this.packets, this.port, name)
    this.players.set(name, extra)
    extra.say = text => this.console(`stage as ${name} ${text}`)
    return extra.connected()
  }

  /** Types `text` for a player who is on the server, also for the real client's. */
  async as (name, ...texts) {
    for (const text of texts) {
      await this.command(`stage as ${name} ${text}`, /\[E2EStage\] (?:done|failed)/)
      await this.tick()
      await sleep(80)
    }
  }

  /** The command of the gallery's plugin content.mjs needs. */
  async gallery (what, file) {
    if (what !== 'sql') return
    const answer = await this.command(`stage sql ${file}`, /\[E2EStage\] (?:done|failed)/)
    if (answer.includes('failed')) throw new Error(answer)
  }

  async run (...commands) {
    const answers = []
    for (const command of commands) answers.push(await this.query(command))
    return answers
  }
}

async function freePort () {
  for (let port = FIRST_PORT; port <= LAST_PORT; port++) {
    const free = await new Promise(resolve => {
      const probe = createServer().once('error', () => resolve(false))
      probe.listen(port, '127.0.0.1', () => probe.close(() => resolve(true)))
    })
    if (free) return port
  }
  throw new Error(`Every port from ${FIRST_PORT} to ${LAST_PORT} is in use.`)
}

/** Compiles plugin/ against the server's libraries and the shown jar. */
export function stagePlugin (jdk, repository, pluginJar) {
  const source = join(E2E, 'screenshots', 'plugin')
  const code = join(source, 'src', 'dev', 'universaladmin', 'e2e', 'screenshots', 'StagePlugin.java')
  const libraries = jarsBelow(join(repository, 'libraries'))
  return compile(jdk, 'stage-plugin', [code, join(source, 'plugin.yml'), pluginJar], [code], [pluginJar, ...libraries],
    ['--release', '21'], ['-C', source, 'plugin.yml'])
}

/** Compiles groups/, which stands in for a permission plugin behind Vault. */
export function groupsPlugin (jdk, repository, vaultJar) {
  const source = join(E2E, 'screenshots', 'groups')
  const code = join(source, 'src', 'dev', 'universaladmin', 'e2e', 'groups', 'GroupsPlugin.java')
  return compile(jdk, 'groups-plugin', [code, join(source, 'plugin.yml'), vaultJar], [code], [vaultJar, ...jarsBelow(join(repository, 'libraries'))],
    ['--release', '21'], ['-C', source, 'plugin.yml'])
}

/** A jar of `sources`, compiled again only if one of `inputs` changed. */
export function compile (jdk, name, inputs, sources, classPath, options, extras = [], manifest) {
  const hash = createHash('sha256')
  for (const input of inputs) hash.update(readFileSync(input))
  const folder = join(CACHE, name)
  const jar = join(folder, `${name}-${hash.digest('hex').slice(0, 12)}.jar`)
  if (existsSync(jar)) return jar
  rmSync(folder, { recursive: true, force: true })
  const classes = join(folder, 'classes')
  mkdirSync(classes, { recursive: true })
  // The class path is far longer than a Windows command line may be.
  const args = join(folder, 'javac.args')
  writeFileSync(args, [...options, '-nowarn', '-proc:none', '-d', quote(classes), '-cp', quote(classPath.join(process.platform === 'win32' ? ';' : ':')),
    ...sources.map(quote)].join('\n'))
  execFileSync(jdk.javac, ['@' + args], { stdio: 'inherit' })
  const create = ['--create', '--file', jar]
  if (manifest) {
    writeFileSync(join(folder, 'manifest.txt'), manifest)
    create.push('--manifest', join(folder, 'manifest.txt'))
  }
  execFileSync(jdk.jar, [...create, ...extras, '-C', classes, '.'], { stdio: 'inherit' })
  return jar
}

export const quote = path => `"${path.replaceAll('\\', '/')}"`

export function jarsBelow (folder) {
  return readdirSync(folder, { recursive: true }).map(name => join(folder, name)).filter(path => path.endsWith('.jar') && statSync(path).isFile())
}
