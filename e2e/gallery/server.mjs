// The gallery's own server: like the ones of the tests, on a fixed port, with less memory and the gallery plugin.

import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFileSync, existsSync, mkdirSync, readFileSync, readdirSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { createServer } from 'node:net'
import { freemem } from 'node:os'
import { join } from 'node:path'
import { CACHE, E2E } from '../lib/config.mjs'
import { Server } from '../lib/server.mjs'
import { sleep } from '../lib/wait.mjs'

const FIRST_PORT = 25700
const LAST_PORT = 25709
const NEEDED_MEMORY = 2.5 * 1024 ** 3

export class GalleryServer extends Server {
  #port

  constructor (name, options) {
    super(name, options)
    copyFileSync(process.env.E2E_GALLERY_JAR, join(this.folder, 'plugins', 'E2EGallery.jar'))
    this.write('bukkit.yml', 'settings:\n  allow-end: true\n  connection-throttle: -1\n')
    // The heap the server class asks for is made for the tests; this one is read last and wins.
    process.env._JAVA_OPTIONS = '-Xmx1200M'
  }

  // The base class picks any free port; here it is always one of ours.
  get port () { return this.#port }
  set port (ignored) {}

  async start () {
    await enoughMemory()
    this.#port = await freePort()
    return super.start()
  }

  /** Runs a command of the gallery plugin and returns its answer. */
  async gallery (what, ...args) {
    const since = this.log.length
    this.console(`gallery ${what} ${args.join(' ')}`)
    const answer = await this.logged(/^\[E2EGallery\] \{"say":"(?!action)|^\[E2EGallery\] gallery .* failed/, { since, timeout: 60_000 })
    if (!answer.startsWith('[E2EGallery] {')) throw new Error(answer)
    return JSON.parse(answer.slice('[E2EGallery] '.length)).data
  }

  /** The actions the visitor's clicks would have run since `since` (an index into the log). */
  actions (since) {
    return this.log.slice(since).filter(({ text }) => text.startsWith('[E2EGallery] {"say":"action"'))
      .map(({ text }) => JSON.parse(text.slice('[E2EGallery] '.length)).of)
  }
}

async function enoughMemory () {
  for (let waited = 0; freemem() < NEEDED_MEMORY; waited++) {
    if (waited % 6 === 0) console.log(`Waiting for 2.5 GB of free memory (${(freemem() / 1024 ** 3).toFixed(1)} GB now) ...`)
    await sleep(10_000)
  }
}

async function freePort () {
  for (let port = FIRST_PORT; port <= LAST_PORT; port++) {
    const free = await new Promise(resolve => {
      const probe = createServer().once('error', () => resolve(false))
      probe.listen(port, '0.0.0.0', () => probe.close(() => resolve(true)))
    })
    if (free) return port
  }
  throw new Error(`Every port from ${FIRST_PORT} to ${LAST_PORT} is in use.`)
}

/** Compiles plugin/ against the server's libraries and the tested jar. */
export function galleryPlugin (jdk, repository, pluginJar) {
  const source = join(E2E, 'gallery', 'plugin')
  const code = join(source, 'src', 'dev', 'universaladmin', 'e2e', 'gallery', 'GalleryPlugin.java')
  const key = createHash('sha256').update(readFileSync(code)).update(readFileSync(join(source, 'plugin.yml')))
    .update(readFileSync(pluginJar)).digest('hex').slice(0, 12)
  const folder = join(CACHE, 'gallery')
  const jar = join(folder, `e2e-gallery-${key}.jar`)
  if (existsSync(jar)) return jar
  rmSync(folder, { recursive: true, force: true })
  const classes = join(folder, 'classes')
  mkdirSync(classes, { recursive: true })
  const quote = path => `"${path.replaceAll('\\', '/')}"`
  const libraries = readdirSync(join(repository, 'libraries'), { recursive: true })
    .map(name => join(repository, 'libraries', name)).filter(path => path.endsWith('.jar') && statSync(path).isFile())
  const args = join(folder, 'javac.args')
  writeFileSync(args, ['--release 21', '-nowarn', '-proc:none', '-d ' + quote(classes),
    '-cp ' + quote([pluginJar, ...libraries].join(process.platform === 'win32' ? ';' : ':')), quote(code)].join('\n'))
  execFileSync(jdk.javac, ['@' + args], { stdio: 'inherit' })
  execFileSync(jdk.jar, ['--create', '--file', jar, '-C', source, 'plugin.yml', '-C', classes, '.'], { stdio: 'inherit' })
  return jar
}
