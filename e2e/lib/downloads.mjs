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
const REPOSITORY = 'https://github.com/universaladmin-mc/UniversalAdmin'
const RELEASES = `${REPOSITORY}/releases/download`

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
 * The newest release before `version`, by the tags of the public repository: a checkout may have none.
 * Without a connection it is the newest one in the cache.
 */
export async function releaseBefore (version) {
  let known
  try {
    known = execFileSync('git', ['ls-remote', '--tags', '--refs', `${REPOSITORY}.git`, 'v*'],
      { encoding: 'utf8', timeout: 60_000, stdio: ['ignore', 'pipe', 'pipe'], env: { ...process.env, GIT_TERMINAL_PROMPT: '0' } })
      .match(/(?<=refs\/tags\/v)\d+\.\d+\.\d+$/gm)
  } catch (error) {
    const folder = join(CACHE, 'releases')
    known = existsSync(folder) ? readdirSync(folder).map(name => /-(\d+\.\d+\.\d+)\.jar$/.exec(name)?.[1]).filter(Boolean) : []
    console.log(`The releases could not be listed (${error.message.split('\n')[0]}) - using the newest cached one.`)
  }
  const before = (known ?? []).filter(other => isBefore(other, version)).sort((a, b) => isBefore(a, b) ? -1 : 1)
  if (!before.length) throw new Error(`No release before ${version} was found.`)
  return before.at(-1)
}

/** Whether a version like 2.1.0 or 2.2.0-SNAPSHOT comes before another one; what follows the numbers does not count. */
export function isBefore (version, other) {
  const [a, b] = [version, other].map(text => /^\d+(?:\.\d+)*/.exec(text)[0].split('.').map(Number))
  for (let i = 0; i < Math.max(a.length, b.length); i++) {
    if ((a[i] ?? 0) !== (b[i] ?? 0)) return (a[i] ?? 0) < (b[i] ?? 0)
  }
  return false
}

/**
 * ViaVersion and ViaBackwards: they let a client join a server that is newer than itself. Needed for
 * Minecraft versions Mineflayer cannot speak yet.
 */
export async function translators (version) {
  const folder = join(CACHE, 'translators', version)
  mkdirSync(folder, { recursive: true })
  const known = join(folder, 'builds.json')
  let builds
  try {
    builds = matchingBuilds(version, await modrinth('viaversion', version), await modrinth('viabackwards', version))
    writeFileSync(known, JSON.stringify(builds))
  } catch (error) {
    if (!existsSync(known)) throw error
    builds = JSON.parse(readFileSync(known, 'utf8'))
    console.log(`ViaVersion could not be looked up (${error.message}) - using the cached build.`)
  }
  const jars = []
  for (const { name, url, sha512 } of builds) {
    const jar = join(folder, name)
    if (!existsSync(jar) || hash('sha512', readFileSync(jar)) !== sha512) await download(url, jar, sha512, 'sha512')
    jars.push(jar)
  }
  return jars
}

/** The builds of a Modrinth project for a Minecraft version, newest first. */
async function modrinth (project, version) {
  const query = new URLSearchParams({ loaders: '["paper"]', game_versions: `["${version}"]` })
  return (await json(`${MODRINTH}/${project}/version?${query}`)).map(build => {
    const file = build.files.find(candidate => candidate.primary) ?? build.files[0]
    return {
      // "5.13.3-SNAPSHOT+1187" is a build of 5.13.3-SNAPSHOT.
      of: build.version_number.split('+')[0],
      released: build.version_type === 'release',
      name: `${project}-${build.version_number.replaceAll(/[^\w.+-]/g, '_')}.jar`,
      url: file.url,
      sha512: file.hashes.sha512
    }
  })
}

/** One of each, of the same version - others do not work together. A release if both have one. */
function matchingBuilds (version, viaVersion, viaBackwards) {
  const pairs = viaVersion
    .map(build => [build, viaBackwards.find(other => other.of === build.of)])
    .filter(([, other]) => other)
  const pair = pairs.find(([build, other]) => build.released && other.released) ?? pairs[0]
  if (!pair) throw new Error(`ViaVersion and ViaBackwards do not support Minecraft ${version} yet`)
  return pair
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
  compile(jdk.javac, code, classes, repository)
  execFileSync(jdk.jar, ['--create', '--file', jar, '-C', source, 'plugin.yml', '-C', classes, '.'], { stdio: 'inherit' })
  return jar
}

/** Compiles one file against the server's own libraries and `jars`. */
export function compile (javac, code, classes, repository, jars = []) {
  mkdirSync(classes, { recursive: true })
  // The class path is far longer than a Windows command line may be.
  const args = classes + '.args'
  const quote = path => `"${path.replaceAll('\\', '/')}"`
  const libraries = [...jarsBelow(join(repository, 'libraries')), ...jars]
  writeFileSync(args, ['--release 21', '-nowarn', '-proc:none', '-d ' + quote(classes),
    '-cp ' + quote(libraries.join(process.platform === 'win32' ? ';' : ':')), quote(code)].join('\n'))
  execFileSync(javac, ['@' + args], { stdio: 'inherit' })
}

/** The language files inside the tested jar, so the expected texts are always the ones it ships. */
export function fromPlugin (jdk, pluginJar) {
  const folder = join(CACHE, 'plugin')
  rmSync(folder, { recursive: true, force: true })
  mkdirSync(folder, { recursive: true })
  execFileSync(jdk.jar, ['--extract', '--file', pluginJar, 'lang', 'plugin.yml'], { cwd: folder, stdio: 'inherit' })
  const version = /^version: *['"]?([^'"\s]+)/m.exec(readFileSync(join(folder, 'plugin.yml'), 'utf8'))[1]
  return { languages: join(folder, 'lang'), version }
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
