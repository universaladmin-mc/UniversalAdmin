// A GitHub with the releases a scenario wants, for the update check: server.flags = github.flags once it runs.

import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFileSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs'
import { createServer as createProxy } from 'node:http'
import { createServer } from 'node:https'
import { dirname, join } from 'node:path'
import { compile } from './downloads.mjs'
import { E2E, RUN } from './config.mjs'

const CORE = 'universaladmin-mc/UniversalAdmin'
const EXTENSION = 'e2e/extension'
const PASSWORD = 'changeit'
const HOSTS = ['api.github.com', 'github.com']

/**
 * The server reaches it like the real one, by name and with HTTPS: it is the server's proxy and answers for GitHub
 * itself, with a certificate only this server trusts. Everything else stays unreachable, as on every test server.
 */
export class GitHub {
  constructor () {
    this.folder = join(RUN, 'github')
    this.tools = dirname(process.env.E2E_JAVA)
    this.releases = new Map()
    /** The paths that were asked for, newest last. */
    this.requests = []
    rmSync(this.folder, { recursive: true, force: true })
    mkdirSync(this.folder, { recursive: true })
    this.keystore = join(this.folder, 'github.p12')
  }

  async start () {
    this.#tool('keytool', '-genkeypair', '-alias', 'github', '-keyalg', 'RSA', '-dname', 'CN=GitHub in the end-to-end tests',
      '-ext', `san=${HOSTS.map(host => `dns:${host}`).join(',')}`, '-validity', '2', '-keystore', this.keystore, '-storetype', 'PKCS12', '-storepass', PASSWORD)
    this.site = createServer({ pfx: readFileSync(this.keystore), passphrase: PASSWORD }, (request, response) => this.#answer(request, response))
    this.proxy = createProxy()
    this.proxy.on('connect', (request, socket) => {
      socket.on('error', () => {})
      if (!HOSTS.some(host => request.url === `${host}:443`)) {
        socket.end('HTTP/1.1 403 Forbidden\r\n\r\n')
        return
      }
      socket.write('HTTP/1.1 200 OK\r\n\r\n')
      this.site.emit('connection', socket)
    })
    await new Promise((resolve, reject) => this.proxy.once('error', reject).listen(0, '127.0.0.1', resolve))
    this.port = this.proxy.address().port
  }

  /** So that neither the process nor a connection stays. */
  stop () {
    this.site?.closeAllConnections()
    this.proxy?.close()
    this.proxy?.closeAllConnections()
  }

  /** What the server's JVM needs to find this instead of GitHub. */
  get flags () {
    return [`-Dhttps.proxyPort=${this.port}`, `-Djavax.net.ssl.trustStore=${this.keystore}`, `-Djavax.net.ssl.trustStorePassword=${PASSWORD}`]
  }

  /** Publishes a UniversalAdmin that is the tested one with another version number. */
  releaseCore (version) {
    const jar = join(this.folder, `universaladmin-core-${version}.jar`)
    copyFileSync(process.env.E2E_PLUGIN_JAR, jar)
    const files = join(this.folder, `core-${version}`)
    mkdirSync(files, { recursive: true })
    execFileSync(join(this.tools, 'jar'), ['--extract', '--file', jar, 'plugin.yml'], { cwd: files, stdio: 'inherit' })
    const descriptor = join(files, 'plugin.yml')
    writeFileSync(descriptor, readFileSync(descriptor, 'utf8').replace(/^version:.*$/m, `version: '${version}'`))
    this.#tool('jar', '--update', '--file', jar, '-C', files, 'plugin.yml')
    this.#release(CORE, version, `universaladmin-core-${version}.jar`, jar)
  }

  /**
   * Publishes a version of the extension.
   *
   * @param {{needs?: string, broken?: boolean}} options `needs` is the UniversalAdmin it asks for, `broken` has a
   *        checksum that does not belong to the jar
   */
  releaseExtension (version, { needs, broken = false } = {}) {
    const name = `e2e-extension-${version}.jar`
    this.#release(EXTENSION, version, name, this.extension(version), { needs, broken })
  }

  /** The jar of a version of the extension, to install it by hand. */
  extension (version) {
    if (!this.classes) {
      this.classes = join(this.folder, 'classes')
      compile(join(this.tools, 'javac'), join(E2E, 'lib', 'extension-plugin', 'src', 'dev', 'universaladmin', 'e2e', 'ExtensionPlugin.java'),
        this.classes, process.env.E2E_PAPER_REPOSITORY, [process.env.E2E_PLUGIN_JAR])
    }
    const files = join(this.folder, `extension-${version}`)
    mkdirSync(files, { recursive: true })
    writeFileSync(join(files, 'plugin.yml'),
      `name: E2EExtension\nversion: '${version}'\nmain: dev.universaladmin.e2e.ExtensionPlugin\napi-version: '1.21.7'\ndepend: [UniversalAdmin]\n`)
    const jar = join(this.folder, `e2e-extension-${version}.jar`)
    this.#tool('jar', '--create', '--file', jar, '-C', files, 'plugin.yml', '-C', this.classes, '.')
    return jar
  }

  /** The names of the jars that were downloaded, oldest first. */
  get downloads () { return this.requests.map(path => path.split('/').at(-1)).filter(name => name.endsWith('.jar')) }

  #release (repository, version, name, jar, { needs, broken } = {}) {
    const content = readFileSync(jar)
    const checksum = createHash('sha256').update(broken ? 'something else' : content).digest('hex')
    this.releases.set(repository, {
      version,
      files: new Map([[name, content], [`${name}.sha256`, `${checksum}  ${name}\n`], ...(needs ? [[`needs-universaladmin-${needs}.txt`, '']] : [])])
    })
  }

  #answer (request, response) {
    this.requests.push(request.url)
    const [, asked] = /^\/repos\/([^/]+\/[^/]+)\/releases\/latest$/.exec(request.url) ?? []
    if (asked) {
      const release = this.releases.get(asked)
      if (!release) return response.writeHead(404).end()
      const page = `https://github.com/${asked}/releases`
      return response.writeHead(200, { 'Content-Type': 'application/json' }).end(JSON.stringify({
        tag_name: `v${release.version}`,
        html_url: `${page}/tag/v${release.version}`,
        prerelease: false,
        assets: [...release.files.keys()].map(name => ({ name, browser_download_url: `${page}/download/v${release.version}/${name}` }))
      }))
    }
    const [, repository, version, name] = /^\/([^/]+\/[^/]+)\/releases\/download\/v([^/]+)\/([^/]+)$/.exec(request.url) ?? []
    const release = this.releases.get(repository)
    const file = release?.version === version ? release.files.get(name) : undefined
    return file === undefined ? response.writeHead(404).end() : response.writeHead(200).end(file)
  }

  #tool (name, ...args) { execFileSync(join(this.tools, name), args, { stdio: ['ignore', 'ignore', 'inherit'] }) }
}
