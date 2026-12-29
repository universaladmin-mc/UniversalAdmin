// Extensions that do nothing, for what UniversalAdmin does with them: updates and statistics.

import { execFileSync } from 'node:child_process'
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname, join } from 'node:path'
import { compile } from './downloads.mjs'
import { E2E, RUN } from './config.mjs'

/** One by somebody else. */
export const OTHER = { name: 'E2EExtension', classes: 'e2e', repository: 'e2e/e2e-extension' }

/** One that UniversalAdmin takes for the official extension, like official('vault', 'UniversalAdminVault'). */
export const official = (id, name) => ({ name, classes: id, repository: `universaladmin-mc/universaladmin-${id}` })

/** The name of the jar in a release. */
export const jarName = ({ repository }, version) => `${repository.split('/')[1]}-${version}.jar`

/**
 * Builds a version of an extension.
 *
 * @param {{name: string, classes: string, repository: string}} extension `classes` is the package below dev.universaladmin
 * @param {{off?: boolean, silent?: boolean}} options `off` switches itself off when it starts, before it names its
 *   repository; `silent` runs and does not name it, like somebody's own version of an extension
 * @returns {string} the jar
 */
export function extensionJar (extension, version, { off = false, silent = false } = {}) {
  const description = off ? 'switched off' : silent ? 'names no repository' : 'does nothing'
  const folder = join(RUN, 'extensions')
  const files = join(folder, `${extension.name}-${extension.classes}-${version}${off ? '-off' : ''}${silent ? '-silent' : ''}`)
  mkdirSync(files, { recursive: true })
  writeFileSync(join(files, 'plugin.yml'), `name: ${extension.name}
version: '${version}'
main: dev.universaladmin.${extension.classes}.ExtensionPlugin
api-version: '1.21.7'
description: ${description}
website: https://github.com/${extension.repository}
depend: [UniversalAdmin]
`)
  const jar = join(files, jarName(extension, version))
  execFileSync(join(dirname(process.env.E2E_JAVA), 'jar'),
    ['--create', '--file', jar, '-C', files, 'plugin.yml', '-C', classesOf(extension.classes, folder), '.'], { stdio: ['ignore', 'ignore', 'inherit'] })
  return jar
}

/** The same code in every package. */
function classesOf (name, folder) {
  const classes = join(folder, `classes-${name}`)
  if (existsSync(classes)) return classes
  const source = join(folder, `source-${name}`)
  mkdirSync(source)
  const code = readFileSync(join(E2E, 'lib', 'extension-plugin', 'src', 'dev', 'universaladmin', 'e2e', 'ExtensionPlugin.java'), 'utf8')
  writeFileSync(join(source, 'ExtensionPlugin.java'), code.replace('package dev.universaladmin.e2e;', `package dev.universaladmin.${name};`))
  compile(join(dirname(process.env.E2E_JAVA), 'javac'), join(source, 'ExtensionPlugin.java'), classes, process.env.E2E_PAPER_REPOSITORY,
    [process.env.E2E_PLUGIN_JAR])
  return classes
}
