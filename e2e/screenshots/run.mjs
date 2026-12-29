// Takes the pictures of a gallery: node screenshots/run.mjs [project] --jar <UniversalAdmin.jar>, see README.md.

import { existsSync, mkdirSync, readdirSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'
import { parseArgs } from 'node:util'

const { values: options, positionals: [name = 'universaladmin'] } = parseArgs({
  allowPositionals: true,
  options: {
    jar: { type: 'string' },
    out: { type: 'string' },
    jars: { type: 'string', default: process.env.E2E_PLUGIN_JARS },
    only: { type: 'string', multiple: true, default: [] },
    launcher: { type: 'string', default: process.env.E2E_LAUNCHER ?? (process.env.APPDATA ? join(process.env.APPDATA, 'PrismLauncher') : undefined) },
    minecraft: { type: 'string', default: '26.3' },
    paper: { type: 'string' }
  }
})
const projects = join(fileURLToPath(import.meta.url), '..', 'projects')
if (!existsSync(join(projects, `${name}.mjs`))) {
  throw new Error(`There is no project ${name}, only ${readdirSync(projects).map(file => file.replace('.mjs', '')).join(', ')}.`)
}
if (!options.launcher) throw new Error('Name the folder of your launcher with --launcher.')
// Before anything of the test library is loaded: it reads both once.
process.env.E2E_MINECRAFT_VERSION = options.minecraft
if (options.jar) process.env.E2E_JAR = resolve(options.jar)

const { open } = await import('./stage.mjs')
const { take } = await import('./shots.mjs')
const { default: project } = await import(`./projects/${name}.mjs`)

const out = resolve(options.out ?? join('.server', 'screenshots', name))
mkdirSync(out, { recursive: true })
const { server, client, close } = await open(project, options)
console.log(`Pictures of ${name} in ${out}:`)
let failed
try {
  failed = await take(project.shots, server, client, out, options.only)
} finally {
  await close()
}
process.exit(failed.length ? 1 : 0)
