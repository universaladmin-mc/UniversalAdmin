// The real client, started from the files a launcher has already downloaded (read only) and with a folder of its own.
// Its window is never shown and the mouse of this computer is not touched, see client/src.

import { execFileSync, spawn } from 'node:child_process'
import { copyFileSync, createWriteStream, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { basename, dirname, join } from 'node:path'
import { E2E } from '../lib/config.mjs'
import { sleep, until } from '../lib/wait.mjs'
import { compile, quote } from './server.mjs'

const running = new Set()
process.on('exit', () => running.forEach(client => client.process?.kill('SIGKILL')))

/**
 * The client of `version` in the folder of Prism Launcher (or MultiMC): its class path and assets.
 * @param mods jars of Fabric mods; without any it is the game as it is
 */
export function findClient (launcher, version, mods = []) {
  const meta = name => JSON.parse(readFileSync(join(launcher, 'meta', ...name.split('/')), 'utf8'))
  if (!existsSync(join(launcher, 'meta', 'net.minecraft', `${version}.json`))) {
    throw new Error(`${launcher} has no Minecraft ${version} - start it there once, or name another folder with --launcher.`)
  }
  const game = meta(`net.minecraft/${version}.json`)
  const lwjgl = game.requires.find(({ uid }) => uid === 'org.lwjgl3')
  const libraries = [...game.libraries, ...meta(`org.lwjgl3/${lwjgl.equals ?? lwjgl.suggests}.json`).libraries]
    .filter(forThisSystem).map(({ name }) => path(launcher, name)).filter(existsSync)
  let main = 'dev.universaladmin.e2e.screenshots.Stage'
  if (mods.length) {
    const loader = newestLoader(launcher, version, meta)
    main = loader.mainClass
    libraries.push(...loader.jars)
  }
  return { version, main, mods, jar: path(launcher, `com.mojang:minecraft:${version}:client`), libraries, assets: join(launcher, 'assets'), index: game.assetIndex.id }
}

/** The newest Fabric Loader whose libraries are all there. */
function newestLoader (launcher, version, meta) {
  const folder = join(launcher, 'meta', 'net.fabricmc.fabric-loader')
  const versions = existsSync(folder) ? readdirSync(folder).filter(name => /^\d/.test(name)).sort((a, b) => b.localeCompare(a, 'en', { numeric: true })) : []
  for (const name of versions) {
    const loader = meta(`net.fabricmc.fabric-loader/${name}`)
    const jars = [...loader.libraries.map(library => library.name), `net.fabricmc:intermediary:${version}`].map(library => path(launcher, library))
    if (jars.every(existsSync)) return { mainClass: loader.mainClass, jars }
  }
  throw new Error(`${launcher} has no Fabric Loader for Minecraft ${version} - start an instance with it there once.`)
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
  const folder = join(E2E, 'screenshots', 'client')
  const source = join(folder, 'src', 'dev', 'universaladmin', 'e2e', 'screenshots')
  const sources = readdirSync(source).map(name => join(source, name))
  const jar = compile(jdk, `stage-client-${files.version}`, [...sources, join(folder, 'fabric.mod.json')], sources, [files.jar, ...files.libraries], [],
    ['-C', folder, 'fabric.mod.json'],
    'Premain-Class: dev.universaladmin.e2e.screenshots.HiddenWindow\n')
  // Fabric Loader wants it among the mods.
  const classPath = [...(files.mods.length ? [] : [jar]), ...files.libraries, files.jar]
  const known = jar.replace(/\.jar$/, '.packets.json')
  if (!existsSync(known)) {
    const folder = join(jar, '..', 'packets')
    mkdirSync(folder, { recursive: true })
    const args = join(folder, 'java.args')
    writeFileSync(args, `-cp ${quote([jar, ...classPath].join(process.platform === 'win32' ? ';' : ':'))}`)
    const printed = execFileSync(jdk.java, ['-Xmx500M', '@' + args, 'dev.universaladmin.e2e.screenshots.PacketIds'],
      { cwd: folder, encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'], maxBuffer: 1 << 26 })
    writeFileSync(known, /^(?:.*\s)?packets (\{.*\})\s*$/m.exec(printed)[1])
  }
  return { ...files, stage: jar, mods: files.mods.length ? [jar, ...files.mods] : [], classPath, packets: JSON.parse(readFileSync(known, 'utf8')) }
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
  telemetryOptInExtra: false,
  ...Object.fromEntries(['master', 'music', 'record', 'weather', 'block', 'hostile', 'neutral', 'player', 'ambient', 'voice', 'ui']
    .map(sound => [`soundCategory_${sound}`, 0.0]))
}

export class Client {
  constructor (jdk, files, folder, { username, port, width = 1920, height = 1080, options = {}, settings = {} }) {
    Object.assign(this, { jdk, files, folder, username, port, width, height, asked: 0, waiting: new Map() })
    rmSync(folder, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 })
    mkdirSync(join(folder, 'tmp'), { recursive: true })
    writeFileSync(join(folder, 'options.txt'), Object.entries({ ...OPTIONS, ...options }).map(([key, value]) => `${key}:${value}\n`).join(''))
    mkdirSync(join(folder, 'mods'))
    for (const mod of files.mods) copyFileSync(mod, join(folder, 'mods', basename(mod)))
    for (const [file, content] of Object.entries(settings)) {
      mkdirSync(dirname(join(folder, file)), { recursive: true })
      writeFileSync(join(folder, file), content)
    }
  }

  async start () {
    const args = join(this.folder, 'java.args')
    writeFileSync(args, `-cp ${quote(this.files.classPath.join(process.platform === 'win32' ? ';' : ':'))}`)
    this.process = spawn(this.jdk.java, [
      '-Xmx2G', '-XX:StackShadowPages=32', '--enable-native-access=ALL-UNNAMED', `-javaagent:${this.files.stage}`,
      `-Djava.io.tmpdir=${join(this.folder, 'tmp')}`,
      // Nothing leaves this computer: neither the proxy nor these services exist.
      '-Dhttp.proxyHost=127.0.0.1', '-Dhttp.proxyPort=9', '-Dhttps.proxyHost=127.0.0.1', '-Dhttps.proxyPort=9',
      ...['auth', 'account', 'session', 'services', 'profiles', 'discovery'].map(service => `-Dminecraft.api.${service}.host=http://127.0.0.1:9`),
      '@' + args, this.files.main,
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
    const log = createWriteStream(join(this.folder, 'client.log'))
    this.process.stderr.pipe(log)
    let rest = ''
    this.process.stdout.setEncoding('utf8').on('data', chunk => {
      const lines = (rest + chunk).split(/\r?\n/)
      rest = lines.pop()
      for (const line of lines) {
        if (!line.startsWith('stage ')) {
          if (!log.writableEnded) log.write(line + '\n')
          continue
        }
        const answer = JSON.parse(line.slice('stage '.length))
        this.waiting.get(answer.id)?.(answer)
        this.waiting.delete(answer.id)
      }
    })
    let state
    await until(async () => !this.process || (state = await this.state()).ready,
      { timeout: 180_000, message: () => `the client to join, see ${join(this.folder, 'client.log')}. It says: ${JSON.stringify(state)}` })
    if (!this.process) throw new Error(`The client ended, see ${join(this.folder, 'client.log')}`)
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

  /** The world is there and stands still: the loading screen is gone, no more chunks come, and they had time to be drawn. */
  async settled () {
    await until(async () => !(await this.state()).screen, { timeout: 60_000, message: 'the world to be loaded' })
    for (let before = -1, now = 0; before !== now;) {
      before = now
      await sleep(6_000)
      now = (await this.state()).chunks
    }
    await sleep(6_000)
  }

  /** Joins the server again, after a shot for which the viewer had to leave it. */
  async join () {
    let state
    await this.ask({ do: 'join', address: `127.0.0.1:${this.port}` })
    await until(async () => (state = await this.state()).ready,
      { timeout: 60_000, message: () => `the client to join again. There is: ${JSON.stringify(state)}` })
    await this.settled()
  }

  /** Leaves the server and shows it in the list of servers, once it has answered. */
  async servers (name) {
    const order = { do: 'servers', name, address: `127.0.0.1:${this.port}` }
    await this.ask(order)
    // Asked again when the viewer is no longer counted: the server keeps its answer for five seconds.
    await sleep(7_000)
    await this.ask(order)
    let state
    await until(async () => !['INITIAL', 'PINGING'].includes((state = await this.state()).server ?? 'INITIAL'),
      { timeout: 20_000, message: () => `the server in the list. There is: ${JSON.stringify(state)}` })
    // The bars for the connection are drawn one after the other.
    await sleep(1_500)
    return state
  }

  /** Waits for a menu whose title has `title` in it, and for its contents. */
  async screen (title) {
    let state
    await until(async () => {
      state = await this.state()
      return same(state.title, title) && !Object.values(state.slots ?? {}).some(name => name.startsWith('Loading'))
    }, { timeout: 20_000, message: () => `"${title}" on the screen. There is: ${JSON.stringify(state)}` })
    // Menus that load something are drawn a second time.
    await sleep(700)
    return this.state()
  }

  /** Waits for one of the game's own forms, and returns its parts. */
  async form () {
    let state
    await until(async () => (state = await this.state()).screen?.endsWith('DialogScreen'),
      { timeout: 20_000, message: () => `a form on the screen. There is: ${JSON.stringify(state)}` })
    await sleep(300)
    return state.widgets
  }

  /** Presses a button of a form that goes through its choices, until it shows `choice`. */
  async choose (button, choice) {
    for (let presses = 0; presses < 20; presses++) {
      const { text } = (await this.form()).find(part => part.text?.startsWith(`${button}:`)) ?? {}
      if (!text) throw new Error(`No "${button}" in this form`)
      if (text === `${button}: ${choice}`) return
      await this.press(text)
    }
    throw new Error(`"${button}" never shows "${choice}"`)
  }

  /** Fills the text fields of a form, from the top. */
  async type (...texts) {
    for (const [field, text] of texts.entries()) await this.ask({ do: 'type', field, text })
  }

  /**
   * The slot of an item by its name, or by the first of several that is there - names change between versions. A coloured
   * pane comes last, and a part of a name after a whole one.
   */
  async slot (...names) {
    const { slots = {}, panes = [] } = await this.state()
    const all = Object.entries(slots)
    for (const isPane of [false, true]) {
      const some = all.filter(([slot]) => panes.includes(Number(slot)) === isPane)
      for (const name of names.flat()) {
        const found = some.find(([, text]) => text.toLowerCase() === name.toLowerCase()) ?? some.find(([, text]) => same(text, name))
        if (found) return Number(found[0])
      }
    }
    throw new Error(`No "${names.flat().join('" or "')}" on this page: ${JSON.stringify(slots)}`)
  }

  /** @param button 1 is the left, 3 the right one */
  async click (name, button = 1) {
    const slot = typeof name === 'number' ? name : await this.slot(name)
    // The game only knows what is below the mouse once it has drawn it.
    await this.ask({ do: 'point', slot })
    await sleep(150)
    return this.ask({ do: 'click', slot, button })
  }

  /** Clicks a button of a form by its text. */
  async press (text) {
    const { widgets = [] } = await this.state()
    const found = widgets.find(widget => widget.text === text) ?? widgets.find(widget => widget.text.includes(text))
    if (!found) throw new Error(`No "${text}" in this form: ${JSON.stringify(widgets)}`)
    await this.ask({ do: 'point', x: found.x, y: found.y })
    await sleep(150)
    return this.ask({ do: 'click', x: found.x, y: found.y })
  }

  async hover (...names) { return this.ask({ do: 'point', slot: typeof names[0] === 'number' ? names[0] : await this.slot(names) }) }

  /** The mouse on a part of a form, by its text; `aside` moves it to the right of the middle. */
  async over (text, aside = 0) {
    const { widgets = [] } = await this.state()
    const found = widgets.find(widget => widget.text?.includes(text))
    if (!found) throw new Error(`No "${text}" in this form: ${JSON.stringify(widgets)}`)
    return this.ask({ do: 'point', x: found.x + aside, y: found.y })
  }

  /** The mouse where it is on nothing. */
  async away () { return this.ask({ do: 'point', x: 2, y: 2 }) }

  close () { return this.ask({ do: 'close' }) }

  /** With or without everything that is not the world or a menu (F1). */
  hud (shown) { return this.ask({ do: 'hud', shown }) }

  async shot (file) {
    // A few frames, so that everything that was just asked for is on the picture - but no news about recipes.
    await sleep(400)
    await this.state()
    await sleep(80)
    return this.ask({ do: 'shot', file: file.replaceAll('\\', '/') })
  }

  async stop () {
    if (!this.process) return
    const ended = new Promise(resolve => this.process.once('exit', resolve))
    this.process.stdin.end()
    await Promise.race([ended, sleep(10_000).then(() => this.process?.kill('SIGKILL'))])
  }
}

/** Whether `text` has `part` in it, or one of several, in capital letters or not. */
function same (text, part) {
  return [part].flat().some(one => text?.toLowerCase().includes(one.toLowerCase()))
}
