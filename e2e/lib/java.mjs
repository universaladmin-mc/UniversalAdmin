// Finds a JDK (not just a JRE: the helper plugin is compiled with its javac)
// new enough for a Minecraft version.

import { existsSync, readFileSync, readdirSync, realpathSync } from 'node:fs'
import { delimiter, dirname, join } from 'node:path'
import { homedir } from 'node:os'

const EXE = process.platform === 'win32' ? '.exe' : ''

/** Java 21 runs 1.21.x, the year-numbered versions (26.x) need 25. */
export function requiredJava (minecraftVersion) {
  return minecraftVersion.startsWith('1.') ? 21 : 25
}

/** @returns {{home: string, java: string, javac: string, jar: string, major: number}} */
export function findJdk (required) {
  const found = candidates().map(describe).filter(jdk => jdk && jdk.major >= required)
  if (found.length === 0) {
    throw new Error(`No JDK ${required} or newer found - set E2E_JAVA_HOME (or JAVA_HOME) to one.`)
  }
  // The version Paper is made for first; a newer one only if there is nothing closer.
  return found.sort((a, b) => a.major - b.major)[0]
}

function candidates () {
  const env = process.env
  if (env.E2E_JAVA_HOME) return [env.E2E_JAVA_HOME]
  const homes = [env.JAVA_HOME_21_X64, env.JAVA_HOME_25_X64, env.JAVA_HOME_21_ARM64, env.JAVA_HOME_25_ARM64, env.JAVA_HOME]
  // The toolchains Gradle downloaded to build the plugin.
  const gradle = join(env.GRADLE_USER_HOME || join(homedir(), '.gradle'), 'jdks')
  if (existsSync(gradle)) {
    for (const name of readdirSync(gradle)) {
      homes.push(join(gradle, name), join(gradle, name, 'Contents', 'Home'))
    }
  }
  for (const folder of (env.PATH ?? '').split(delimiter)) {
    const java = join(folder, 'java' + EXE)
    if (folder && existsSync(java)) homes.push(dirname(dirname(realpathSync(java))))
  }
  return homes.filter(Boolean)
}

function describe (home) {
  const java = join(home, 'bin', 'java' + EXE)
  const javac = join(home, 'bin', 'javac' + EXE)
  const jar = join(home, 'bin', 'jar' + EXE)
  const release = join(home, 'release')
  if (![java, javac, jar, release].every(existsSync)) return null
  const version = /JAVA_VERSION="([^"]+)"/.exec(readFileSync(release, 'utf8'))?.[1]
  return version ? { home, java, javac, jar, major: Number(version.split(/[._+-]/)[0]) } : null
}
