// The real client, started from the files a launcher has already downloaded (read only) and with a folder of its own.
// Its window is never shown and the mouse of this computer is not touched, see client/src.

import { execFileSync, spawn } from 'node:child_process'
import { createWriteStream, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { E2E } from '../lib/config.mjs'
import { sleep, until } from '../lib/wait.mjs'
import { compile, quote } from './server.mjs'

const running = new Set()
process.on('exit', () => running.forEach(client => client.process?.kill('SIGKILL')))

/** The client of `version` in the folder of Prism Launcher (or MultiMC): its class path and assets. */
export function findClient (launcher, version) {
  const meta = name => JSON.parse(readFileSync(join(launcher, 'meta', ...name.split('/')), 'utf8'))
  if (!existsSync(join(launcher, 'meta', 'net.minecraft', `${version}.json`))) {
    throw new Error(`${launcher} has no Minecraft ${version} - start it there once, or name another folder with --launcher.`)
  }
  const game = meta(`net.minecraft/${version}.json`)
  const lwjgl = game.requires.find(({ uid }) => uid === 'org.lwjgl3')
  const libraries = [...game.libraries, ...meta(`org.lwjgl3/${lwjgl.equals ?? lwjgl.suggests}.json`).libraries]
    .filter(forThisSystem).map(({ name }) => path(launcher, name)).filter(existsSync)
  return { version, jar: path(launcher, `com.mojang:minecraft:${version}:client`), libraries, assets: join(launcher, 'assets'), index: game.assetIndex.id }
}

function forThisSystem ({ rules }) {
  if (!rules) return true
  const system = { win32: 'windows', darwin: 'osx', linux: 'linux' }[process.platform]
  return rules.reduce((allowed, { action, os }) => !os || os.name === system || os.name === `${system}-x86_64` ? action === 'allow' : allowed, false)
}

function path (launcher, name) {
  const [group, artifact, version, classifier] = name.split(':')
  return join(launcher, 'libraries', ...group.split('.'), artifact, version, `${artifact}-${version}${classifier ? `-${classifier}` : ''}.jar`)
}

/** Compiles client/ against the client, and asks it for its packet numbers. */
export function prepareClient (jdk, files) {
  const source = join(E2E, 'screenshots', 'client', 'src', 'dev', 'universaladmin', 'e2e', 'screenshots')
  const sources = readdirSync(source).map(name => join(source, name))
  const jar = compile(jdk, `stage-client-${files.version}`, sources, sources, [files.jar, ...files.libraries], [], [],
    'Premain-Class: dev.universaladmin.e2e.screenshots.HiddenWindow\n')
  const classPath = [jar, ...files.libraries, files.jar]
  const known = jar.replace(/\.jar$/, '.packets.json')
  if (!existsSync(known)) {
    const folder = join(jar, '..', 'packets')
    mkdirSync(folder, { recursive: true })
    const args = join(folder, 'java.args')
    writeFileSync(args, `-cp ${quote(classPath.join(process.platform === 'win32' ? ';' : ':'))}`)
    const printed = execFileSync(jdk.java, ['-Xmx500M', '@' + args, 'dev.universaladmin.e2e.screenshots.PacketIds'],
      { cwd: folder, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 1 << 26 })
    writeFileSync(known, /^(?:.*\s)?packets (\{.*\})\s*$/m.exec(printed)[1])
  }
  return { ...files, classPath, packets: JSON.parse(readFileSync(known, 'utf8')) }
}

/** What makes a picture calm and readable; everything else is the game's default. */
const OPTIONS = {
  guiScale: 4,
  lang: '"en_us"',
  renderDistance: 12,
  simulationDistance: 5,
  maxFps: 30,
  enableVsync: false,
  inactivityFpsLimit: '"minimized"',
  fov: 0.0,
  bobView: false,
  pauseOnLostFocus: false,
  tutorialStep: 'none',
  onboardAccessibility: false,
  skipMultiplayerWarning: true,
  joinedFirstServer: true,
  realmsNotifications: false,
  narrator: 0,
  menuBackgroundBlurriness: 2,
  telemetryOptInExtra: false,
  ...Object.fromEntries(['master', 'music', 'record', 'weather', 'block', 'hostile', 'neutral', 'player', 'ambient', 'voice', 'ui']
    .map(sound => [`soundCategory_${sound}`, 0.0]))
}

export class Client {
  constructor (jdk, files, folder, { username, port, width = 1920, height = 1080, options = {} }) {
    Object.assign(this, { jdk, files, folder, username, port, width, height, asked: 0, waiting: new Map() })
    rmSync(folder, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 })
    mkdirSync(join(folder, 'tmp'), { recursive: true })
    writeFileSync(join(folder, 'options.txt'), Object.entries({ ...OPTIONS, ...options }).map(([key, value]) => `${key}:${value}\n`).join(''))
  }

  async start () {
    const args = join(this.folder, 'java.args')
    writeFileSync(args, `-cp ${quote(this.files.classPath.join(process.platform === 'win32' ? ';' : ':'))}`)
    this.process = spawn(this.jdk.java, [
      '-Xmx2G', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED', `-javaagent:${this.files.classPath[0]}`,
      `-Djava.io.tmpdir=${join(this.folder, 'tmp')}`,
      // Nothing leaves this computer: neither the proxy nor these services exist.
      '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9', '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9',
      ...['auth', 'account', 'session', 'services', 'profiles', 'discovery'].map(service => `-Dminecraft.api.${service}.host=http://127.0.0.1:9`),
      '@' + args, 'dev.universaladmin.e2e.screenshots.Stage',
      // Nobody's account: an offline name on a server that does not ask Mojang.
      '--offlineDeveloperMode', '--username', this.username, '--uuid', '00000000-0000-3000-8000-000000000000', '--accessToken', '0',
      '--version', this.files.version, '--versionType', 'release', '--gameDir', this.folder,
      '--assetsDir', this.files.assets, '--assetIndex', this.files.index,
      '--width', String(this.width), '--height', String(this.height), '--quickPlayMultiplayer', `127.0.0.1:${this.port}`
    ], { cwd: this.folder, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true, env: { ...process.env, _JAVA_OPTIONS: '' } })
    running.add(this)
    this.process.once('exit', code => {
      running.delete(this)
      this.process = null
      for (const answer of this.waiting.values()) answer({ error: `the client ended (${code}), see ${join(this.folder, 'client.log')}` })
    })
    this.process.stdin.on('error', () => {})
    this.process.stderr.pipe(createWriteStream(join(this.folder, 'client.log')))
    let rest = ''
    this.process.stdout.setEncoding('utf8').on('data', chunk => {
      const lines = (rest + chunk).split(/\r?\n/)
      rest = lines.pop()
      for (const line of lines) {
        if (!line.startsWith('stage ')) continue
        const answer = JSON.parse(line.slice('stage '.length))
        this.waiting.get(answer.id)?.(answer)
        this.waiting.delete(answer.id)
      }
    })
    await until(async () => (await this.state()).ready, { timeout: 180_000, message: `the client to join, see ${join(this.folder, 'client.log')}` })
    return this
  }

  /** @returns what is on the screen afterwards, see Stage#state */
  async ask (order) {
    if (!this.process) throw new Error('The client is not running')
    const id = ++this.asked
    const answer = await new Promise(resolve => {
      this.waiting.set(id, resolve)
      this.process.stdin.write(JSON.stringify({ id, ...order }) + '\n')
    })
    if (answer.error) throw new Error(`${JSON.stringify(order)}: ${answer.error}`)
    if (answer.hidden === false || answer.focused) {
      this.stop()
      throw new Error('The window of the client became visible - stopped.')
    }
    return answer
  }

  state () { return this.ask({ do: 'state' }) }

  /** The world is there and stands still: the loading screen is gone, and the chunks had time to be drawn. */
  async settled () {
    await until(async () => !(await this.state()).screen, { timeout: 60_000, message: 'the world to be loaded' })
    await sleep(12_000)
  }

  /** Waits for a screen whose title has `title` in it (and an item called like `item`, if given), and for its contents. */
  async screen (title, item) {
    let state
    await until(async () => {
      state = await this.state()
      return state.title?.includes(title) && !Object.values(state.slots ?? {}).some(name => name.startsWith('Loading')) &&
        (!item || Object.values(state.slots).some(name => name.includes(item)))
    }, { timeout: 15_000, message: () => `"${title}"${item ? ` with "${item}"` : ''} on the screen. There is: ${JSON.stringify(state)}` })
    return state
  }

  /** The slot of the item called `name`, or else of one whose name has it in it; a coloured pane only if nothing else is. */
  async slot (name) {
    const { slots = {}, panes = [] } = await this.state()
    const all = Object.entries(slots).sort(([a], [b]) => panes.includes(Number(a)) - panes.includes(Number(b)))
    const found = all.find(([, text]) => text === name) ?? all.find(([, text]) => text.includes(name))
    if (!found) throw new Error(`No "${name}" on this page: ${JSON.stringify(slots)}`)
    return Number(found[0])
  }

  async click (name, button = 0) { return this.ask({ do: 'click', slot: typeof name === 'number' ? name : await this.slot(name), button }) }

  async hover (name) { return this.ask({ do: 'point', slot: typeof name === 'number' ? name : await this.slot(name) }) }

  /** The mouse where it is on nothing. */
  async away () { return this.ask({ do: 'point', x: 2, y: 2 }) }

  close () { return this.ask({ do: 'close' }) }

  /** With or without everything that is not the world or a menu (F1). */
  hud (shown) { return this.ask({ do: 'hud', shown }) }

  async shot (file) {
    // A few frames, so that everything that was just asked for is on the picture.
    await sleep(400)
    return this.ask({ do: 'shot', file: file.replaceAll('\\', '/') })
  }

  async stop () {
    if (!this.process) return
    const ended = new Promise(resolve => this.process.once('exit', resolve))
    this.process.stdin.end()
    await Promise.race([ended, sleep(10_000).then(() => this.process?.kill('SIGKILL'))])
  }
}
