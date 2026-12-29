// Finds in seconds what a scenario only finds out when it gets there: npm --prefix e2e run check
// See lib/names.mjs.

import { existsSync, readdirSync, readFileSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { E2E } from './lib/config.mjs'
import { exportsOf, problems } from './lib/names.mjs'
import { textsOf } from './lib/texts.mjs'

const REPOSITORY = dirname(E2E)
process.env.E2E_LANG_DIR = join(REPOSITORY, 'src/main/resources/lang')

const files = ['.', 'lib', 'scenarios'].flatMap(folder => readdirSync(join(E2E, folder))
  .filter(name => name.endsWith('.mjs')).map(name => join(E2E, folder, name)))
let found = 0
for (const file of files) {
  const exported = name => {
    const other = join(dirname(file), name)
    return name.startsWith('.') ? existsSync(other) ? exportsOf(readFileSync(other, 'utf8')) : new Set() : null
  }
  for (const { line, text } of problems(readFileSync(file, 'utf8'), { texts: textsOf, exported })) {
    found++
    const place = relative(REPOSITORY, file).replaceAll('\\', '/')
    console.log(`${place}:${line} ${text}`)
    if (process.env.GITHUB_ACTIONS) console.log(`::error file=${place},line=${line}::${text}`)
  }
}
console.log(found ? `${found} ${found === 1 ? 'mistake' : 'mistakes'} in ${files.length} files.` : `Checked ${files.length} files.`)
process.exitCode = found ? 1 : 0
