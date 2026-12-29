// Finds and compiles what a run needs. Imported only after run.mjs has put the version into the environment.

import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { basename, delimiter, dirname, join, resolve } from 'node:path'
import { CACHE, MINECRAFT_VERSION, pluginJar } from '../lib/config.mjs'
import { helperPlugin, paper } from '../lib/downloads.mjs'
import { findJdk, requiredJava } from '../lib/java.mjs'
import { findClient, prepareClient } from './client.mjs'
import { groupsPlugin, stagePlugin } from './server.mjs'

/**
 * @param {{launcher: string, paper?: string, jars?: string, project: {plugins?: string[], mods?: string[], groups?: boolean}}} options
 *        `paper` is a jar to use instead of the newest build from PaperMC, `jars` the folder with the plugins and mods of the project
 */
export async function prepare ({ launcher, paper: paperJar, jars: folder, project }) {
  const plugins = (project.plugins ?? []).map(name => jarNamed(name, folder))
  const mods = (project.mods ?? []).map(name => jarNamed(name, folder))
  const jdk = findJdk(requiredJava(MINECRAFT_VERSION))
  const jar = pluginJar()
  const files = prepareClient(jdk, findClient(launcher, MINECRAFT_VERSION, mods))
  const server = paperJar ? unpacked(jdk, resolve(paperJar)) : await paper(MINECRAFT_VERSION, jdk)
  if (project.groups) plugins.push(groupsPlugin(jdk, server.repository, jarNamed('Vault', folder)))
  Object.assign(process.env, {
    E2E_RUNNER: String(process.pid),
    E2E_JAVA: jdk.java,
    E2E_PAPER_JAR: server.jar,
    E2E_PAPER_REPOSITORY: server.repository,
    E2E_PLUGIN_JAR: jar,
    E2E_HELPER_JAR: helperPlugin(jdk, server.repository),
    E2E_STAGE_JAR: stagePlugin(jdk, server.repository, jar),
    E2E_DEFAULT_CONFIG: defaultConfig(jdk, jar),
    E2E_EXTRA_PLUGINS: plugins.join(delimiter),
    E2E_LIBRARIES: folder ? join(resolve(folder), 'libraries') : ''
  })
  return { jdk, jar, files }
}

/** The newest jar of a plugin or mod in `folder`. Nothing is downloaded: those of others have their own terms. */
function jarNamed (name, folder) {
  if (!folder) throw new Error('Name the folder with the jars of the other plugins with --jars.')
  const version = file => file.toLowerCase().startsWith(name.toLowerCase()) && /^[- ]v?(\d.*)\.jar$/i.exec(file.slice(name.length))?.[1]
  const jars = readdirSync(resolve(folder)).filter(version).sort((a, b) => version(a).localeCompare(version(b), 'en', { numeric: true }))
  if (!jars.length) throw new Error(`There is no ${name}-<version>.jar in ${resolve(folder)}.`)
  return join(resolve(folder), jars.at(-1))
}

/** The config.yml of a new server. */
function defaultConfig (jdk, jar) {
  const folder = join(CACHE, 'stage-config')
  rmSync(folder, { recursive: true, force: true })
  mkdirSync(folder, { recursive: true })
  execFileSync(jdk.jar, ['--extract', '--file', jar, 'config.yml'], { cwd: folder })
  return join(folder, 'config.yml')
}

/** A Paper jar that is already here. If its libraries are next to it, nothing is downloaded. */
function unpacked (jdk, jar) {
  if (existsSync(join(dirname(jar), 'libraries'))) return { jar, repository: dirname(jar) }
  const repository = join(CACHE, 'paper-jars', basename(jar, '.jar'))
  if (!existsSync(join(repository, '.complete'))) {
    mkdirSync(repository, { recursive: true })
    execFileSync(jdk.java, ['-Dpaperclip.patchonly=true', `-DbundlerRepoDir=${repository}`, '-jar', jar],
      { cwd: repository, stdio: ['ignore', 'ignore', 'inherit'] })
    writeFileSync(join(repository, '.complete'), '')
  }
  return { jar, repository }
}
