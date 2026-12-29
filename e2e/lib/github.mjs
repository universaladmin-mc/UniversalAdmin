// A GitHub with the releases a scenario wants, for the update check: server.flags = github.flags once it runs.

import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { copyFileSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { basename, dirname, join } from 'node:path'
import { extensionJar, OTHER } from './extension.mjs'
import { Sites } from './sites.mjs'

const CORE = 'universaladmin-mc/UniversalAdmin'

export class GitHub extends Sites {
  constructor () {
    const answer = (request, response) => this.#answer(request, response)
    super('github', { 'api.github.com': answer, 'github.com': answer })
    this.releases = new Map()
    /** The paths that were asked for, newest last. */
    this.requests = []
  }

  /**
   * Publishes a UniversalAdmin that is the tested one with another version number.
   *
   * @param {string[]} notes names of files without content that are part of the release, see docs/release/releasing.md
   */
  releaseCore (version, notes = []) {
    const jar = join(this.folder, `universaladmin-core-${version}.jar`)
    copyFileSync(process.env.E2E_PLUGIN_JAR, jar)
    const files = join(this.folder, `core-${version}`)
    mkdirSync(files, { recursive: true })
    const tool = join(dirname(process.env.E2E_JAVA), 'jar')
    execFileSync(tool, ['--extract', '--file', jar, 'plugin.yml'], { cwd: files, stdio: 'inherit' })
    const descriptor = join(files, 'plugin.yml')
    writeFileSync(descriptor, readFileSync(descriptor, 'utf8').replace(/^version:.*$/m, `version: '${version}'`))
    execFileSync(tool, ['--update', '--file', jar, '-C', files, 'plugin.yml'], { stdio: ['ignore', 'ignore', 'inherit'] })
    this.#release(CORE, version, jar, notes)
  }

  /**
   * Publishes a version of an extension.
   *
   * @param {{needs?: string, broken?: boolean, of?: object}} options `needs` is the UniversalAdmin it asks for, `broken`
   *        has a checksum that does not belong to the jar, `of` is the extension, see extension.mjs
   */
  releaseExtension (version, { needs, broken = false, of = OTHER } = {}) {
    this.#release(of.repository, version, extensionJar(of, version), needs ? [`needs-universaladmin-${needs}.txt`] : [], broken)
  }

  #uploads = 0

  /** The names of the jars that were downloaded, oldest first. */
  get downloads () { return this.requests.map(path => path.split('/').at(-1)).filter(name => name.endsWith('.jar')) }

  #release (repository, version, jar, notes, broken = false) {
    const name = basename(jar)
    const content = readFileSync(jar)
    const checksum = createHash('sha256').update(broken ? 'something else' : content).digest('hex')
    this.releases.set(repository, {
      // GitHub gives every upload another one, also under the same name.
      id: ++this.#uploads,
      version,
      files: new Map([[name, content], [`${name}.sha256`, `${checksum}  ${name}\n`], ...notes.map(note => [note, ''])])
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
        assets: [...release.files.keys()].map((name, index) =>
          ({ id: release.id * 1000 + index, name, browser_download_url: `${page}/download/v${release.version}/${name}` }))
      }))
    }
    const [, repository, version, name] = /^\/([^/]+\/[^/]+)\/releases\/download\/v([^/]+)\/([^/]+)$/.exec(request.url) ?? []
    const release = this.releases.get(repository)
    const file = release?.version === version ? release.files.get(name) : undefined
    return file === undefined ? response.writeHead(404).end() : response.writeHead(200).end(file)
  }
}
