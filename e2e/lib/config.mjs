// Where everything lives and what a run tests. The environment variables are
// documented in docs/development/testing.md.

import { existsSync, readdirSync, statSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

export const E2E = resolve(dirname(fileURLToPath(import.meta.url)), '..')
export const ROOT = resolve(E2E, '..')

/** Everything a run writes: downloads in cache/, the test servers in run/. Git-ignored. */
export const WORK = join(E2E, '.server')
export const CACHE = join(WORK, 'cache')
export const RUN = join(WORK, 'run')

export const MINECRAFT_VERSION = process.env.E2E_MINECRAFT_VERSION || '1.21.11'

/** PaperMC and GitHub ask automated clients to say who they are and where to complain. */
export const USER_AGENT = 'universaladmin-mc/UniversalAdmin e2e tests (https://github.com/universaladmin-mc/UniversalAdmin)'

/** E2E_JAR, or the newest build/libs/universaladmin-core-*.jar. */
export function pluginJar () {
  if (process.env.E2E_JAR) {
    const jar = resolve(process.env.INIT_CWD ?? process.cwd(), process.env.E2E_JAR)
    if (!existsSync(jar)) throw new Error(`E2E_JAR does not exist: ${jar}`)
    return jar
  }
  const libs = join(ROOT, 'build', 'libs')
  const jars = (existsSync(libs) ? readdirSync(libs) : [])
    .filter(name => /^universaladmin-core-.*\.jar$/.test(name))
    .map(name => join(libs, name))
    .sort((a, b) => statSync(b).mtimeMs - statSync(a).mtimeMs)
  if (jars.length === 0) {
    throw new Error('No plugin jar in build/libs - run ./gradlew shadowJar first, or set E2E_JAR.')
  }
  return jars[0]
}
