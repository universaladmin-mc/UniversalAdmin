// What a run needs from elsewhere: the Paper server, the released plugin jars
// the upgrade test starts from, and the compiled helper plugin. All of it is
// checked against its published checksum and kept in .server/cache.

import { execFileSync } from 'node:child_process'
import { createHash } from 'node:crypto'
import { existsSync, mkdirSync, readFileSync, readdirSync, renameSync, rmSync, statSync, writeFileSync } from 'node:fs'
import { basename, join } from 'node:path'
import { CACHE, E2E, USER_AGENT } from './config.mjs'

const PAPER_API = 'https://fill.papermc.io/v3/projects/paper'
const MODRINTH = 'https://api.modrinth.com/v2/project'
const RELEASES = 'https://github.com/universaladmin-mc/UniversalAdmin/releases/download'

/**
 * The newest stable Paper build of a Minecraft version, already unpacked and
 * patched. Without a connection an earlier download of the version is used.
 *
 * @returns {Promise<{jar: string, repository: string}>} the server jar, and the folder with its libraries
 */
export async function paper (version, jdk) {
  const folder = join(CACHE, 'paper', version)
  mkdirSync(folder, { recursive: true })
  const known = join(folder, 'build.json')
  let build
  try {
    const builds = await json(`${PAPER_API}/versions/${version}/builds`)
    const newest = builds.find(candidate => candidate.channel === 'STABLE') ?? builds[0]
    if (!newest) throw new Error(`PaperMC has no build for Minecraft ${version}`)
    const { name, url, checksums } = newest.downloads['server:default']
    build = { id: newest.id, name: basename(name), url, sha256: checksums.sha256 }
  } catch (error) {
    if (!existsSync(known)) throw error
    build = JSON.parse(readFileSync(known, 'utf8'))
    console.log(`Paper builds could not be listed (${error.message}) - using the cached ${build.name}.`)
  }
  const jar = join(folder, build.name)
  if (!existsSync(jar) || sha256(readFileSync(jar)) !== build.sha256) {
    console.log(`Downloading ${build.name} ...`)
    // One build per version is enough.
    for (const old of readdirSync(folder)) rmSync(join(folder, old), { recursive: true, force: true })
    await download(build.url, jar, build.sha256)
  }
  writeFileSync(known, JSON.stringify(build))

  const repository = join(folder, 'unpacked')
  const done = join(repository, '.complete')
  if (!existsSync(done)) {
    rmSync(repository, { recursive: true, force: true })
    mkdirSync(repository, { recursive: true })
    execFileSync(jdk.java, ['-Dpaperclip.patchonly=true', `-DbundlerRepoDir=${repository}`, '-jar', jar],
      { cwd: repository, stdio: ['ignore', 'ignore', 'inherit'] })
    writeFileSync(done, '')
  }
  return { jar, repository }
}

/** A released UniversalAdmin core jar, e.g. '1.6.0'. */
export async function release (version) {
  const folder = join(CACHE, 'releases')
  mkdirSync(folder, { recursive: true })
  const name = `universaladmin-core-${version}.jar`
  const jar = join(folder, name)
  if (!existsSync(jar)) {
    const checksum = (await get(`${RELEASES}/v${version}/${name}.sha256`)).toString('utf8').trim().split(/\s+/)[0]
    await download(`${RELEASES}/v${version}/${name}`, jar, checksum)
  }
  return jar
}

/**
 * ViaVersion and ViaBackwards: they let a client join a server that is newer than itself. Needed for
 * Minecraft versions Mineflayer cannot speak yet.
 */
export async function translators (version) {
  const folder = join(CACHE, 'translators', version)
  mkdirSync(folder, { recursive: true })
  const jars = []
  for (const project of ['viaversion', 'viabackwards']) {
    const known = join(folder, `${project}.json`)
    let build
    try {
      const query = new URLSearchParams({ loaders: '["paper"]', game_versions: `["${version}"]` })
      const builds = await json(`${MODRINTH}/${project}/version?${query}`)
      const newest = builds.find(candidate => candidate.version_type === 'release') ?? builds[0]
      if (!newest) throw new Error(`${project} does not support Minecraft ${version} yet`)
      const file = newest.files.find(candidate => candidate.primary) ?? newest.files[0]
      build = { name: `${project}-${newest.version_number.replaceAll(/[^\w.+-]/g, '_')}.jar`, url: file.url, sha512: file.hashes.sha512 }
    } catch (error) {
      if (!existsSync(known)) throw error
      build = JSON.parse(readFileSync(known, 'utf8'))
    }
    const jar = join(folder, build.name)
    if (!existsSync(jar) || hash('sha512', readFileSync(jar)) !== build.sha512) await download(build.url, jar, build.sha512, 'sha512')
    writeFileSync(known, JSON.stringify(build))
    jars.push(jar)
  }
  return jars
}

/** Compiles lib/helper-plugin against the server's own libraries. */
export function helperPlugin (jdk, repository) {
  const source = join(E2E, 'lib', 'helper-plugin')
  const code = join(source, 'src', 'dev', 'universaladmin', 'e2e', 'HelperPlugin.java')
  const descriptor = join(source, 'plugin.yml')
  const key = sha256(Buffer.concat([readFileSync(code), readFileSync(descriptor)])).slice(0, 12)
  const folder = join(CACHE, 'helper')
  const jar = join(folder, `e2e-helper-${key}.jar`)
  if (existsSync(jar)) return jar
  rmSync(folder, { recursive: true, force: true })
  const classes = join(folder, 'classes')
  mkdirSync(classes, { recursive: true })
  // The class path is far longer than a Windows command line may be.
  const args = join(folder, 'javac.args')
  const quote = path => `"${path.replaceAll('\\', '/')}"`
  const libraries = jarsBelow(join(repository, 'libraries'))
  writeFileSync(args, ['--release 21', '-nowarn', '-proc:none', '-d ' + quote(classes),
    '-cp ' + quote(libraries.join(process.platform === 'win32' ? ';' : ':')), quote(code)].join('\n'))
  execFileSync(jdk.javac, ['@' + args], { stdio: 'inherit' })
  execFileSync(jdk.jar, ['--create', '--file', jar, '-C', source, 'plugin.yml', '-C', classes, '.'], { stdio: 'inherit' })
  return jar
}

/** The language files inside the tested jar, so the expected texts are always the ones it ships. */
export function languageFiles (jdk, pluginJar) {
  const folder = join(CACHE, 'lang')
  rmSync(folder, { recursive: true, force: true })
  mkdirSync(folder, { recursive: true })
  execFileSync(jdk.jar, ['--extract', '--file', pluginJar, 'lang'], { cwd: folder, stdio: 'inherit' })
  return join(folder, 'lang')
}

function jarsBelow (folder) {
  return readdirSync(folder, { recursive: true })
    .map(name => join(folder, name))
    .filter(path => path.endsWith('.jar') && statSync(path).isFile())
}

async function json (url) {
  return JSON.parse((await get(url)).toString('utf8'))
}

async function get (url, attempts = 3) {
  for (let attempt = 1; ; attempt++) {
    try {
      const response = await fetch(url, { headers: { 'User-Agent': USER_AGENT }, signal: AbortSignal.timeout(300_000) })
      if (!response.ok) throw new Error(`${url} answered ${response.status}`)
      return Buffer.from(await response.arrayBuffer())
    } catch (error) {
      if (attempt === attempts) throw error
      await new Promise(resolve => setTimeout(resolve, 2_000 * attempt))
    }
  }
}

async function download (url, target, expected, algorithm = 'sha256') {
  const content = await get(url)
  const actual = hash(algorithm, content)
  if (actual !== expected) throw new Error(`${url}: the ${algorithm} checksum is ${actual}, expected ${expected}`)
  const partial = target + '.part'
  writeFileSync(partial, content)
  renameSync(partial, target)
}

function sha256 (content) { return hash('sha256', content) }

function hash (algorithm, content) { return createHash(algorithm).update(content).digest('hex') }
