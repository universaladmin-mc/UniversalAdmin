// The menu gallery: every page of /admin as a picture, taken from a real server - see docs/development/testing.md.
//
//   node e2e/gallery/run.mjs [--out <folder>] [--lang en,de] [--render]
//
// --render draws the pages of the last run again, without a server.

import { mkdirSync, writeFileSync } from 'node:fs'
import { join, resolve } from 'node:path'
import { parseArgs } from 'node:util'
import { WORK } from '../lib/config.mjs'
import { writeMap } from './map.mjs'
import { render } from './render.mjs'

const { values: options } = parseArgs({
  options: {
    out: { type: 'string', default: join(WORK, 'gallery') },
    lang: { type: 'string', default: 'en,de' },
    render: { type: 'boolean', default: false }
  }
})
const LANGUAGES = { en: { game: 'en_us', plugin: 'en_US' }, de: { game: 'de_de', plugin: 'de_DE' } }
/** Pages that show whether something is on. */
const SWITCHES = ['main-menu', 'moderation.home', 'chat.home', 'nick.home', 'server.home', 'server.maintenance', 'whitelist.home'].map(name => `core:${name}`)
/** Pages with something on them that only a network has. */
const NETWORK_SHOWS = ['main-menu', 'players.online', 'players.profile', 'server.home', 'server.maintenance', 'whitelist.home'].map(name => `core:${name}`)
const out = resolve(process.env.INIT_CWD ?? process.cwd(), options.out)
const languages = options.lang.split(',')

if (!options.render) await photograph()
for (const language of languages) await render(join(out, language), language)
writeMap(out, languages)
console.log(`Done: ${out}`)
process.exit()

async function photograph () {
  const { prepare } = await import('./environment.mjs')
  await prepare()
  const { GalleryServer } = await import('./server.mjs')
  const { CONFIG, NETWORK_NAME, VIEWER, fill, populate, switchOff, switchOn, switchOnForNow } = await import('./content.mjs')
  const { Crawler } = await import('./crawl.mjs')
  const { texts } = await import('../lib/texts.mjs')
  process.env.E2E_GALLERY_NETWORK = NETWORK_NAME
  const server = new GalleryServer('gallery', { properties: { 'allow-nether': true, 'max-players': 60 }, config: CONFIG })
  try {
    console.log('Filling the server ...')
    await server.start()
    await fill(server)
    await server.start()
    await populate(server)
    const look = async (language, options) => {
      const viewer = await server.join(VIEWER, { op: true, language: LANGUAGES[language].game })
      await server.gallery('visitor', VIEWER)
      return new Crawler(server, viewer, texts(LANGUAGES[language].plugin), options)
    }
    let first
    for (const language of languages) {
      const started = Date.now()
      const crawler = await look(language)
      if (first) await crawler.retrace(first)
      else first = await crawler.run()
      save(language, 'network', crawler)
      console.log(`${language}: ${crawler.pages.length} pages and ${crawler.forms.length} forms, ${crawler.clicks} clicks, ` +
        `${Math.round((Date.now() - started) / 1000)} s${crawler.missing?.length ? `. Not found again: ${crawler.missing.join(', ')}` : ''}`)
    }

    // The pages that look different once something is switched on ...
    const extra = Object.fromEntries(languages.map(language => [language, []]))
    await switchOn(server)
    for (const language of languages) {
      const crawler = await look(language)
      await switchOnForNow(server, crawler.player)
      await crawler.retrace({ pages: onePerId(first.pages, SWITCHES), forms: [] })
      extra[language].push(...crawler.pages.map(page => ({ ...page, note: 'Everything switched on:' })))
    }
    // ... and the ones that show less on a server without a network, which is what most servers are.
    await switchOff(server)
    await server.stop()
    delete process.env.E2E_GALLERY_NETWORK
    await server.start()
    await populate(server)
    let alone
    for (const language of languages) {
      const crawler = await look(language, { depth: 3, only: NETWORK_SHOWS })
      if (alone) await crawler.retrace(alone)
      else alone = await crawler.run()
      extra[language].push(...onePerId(crawler.pages, NETWORK_SHOWS).map(page => ({ ...page, note: 'Without network mode:' })))
    }
    for (const language of languages) {
      writeFileSync(join(out, language, 'extra.json'), JSON.stringify(extra[language].map((page, index) =>
        ({ ...page, number: `x${index + 1}`, edges: [], back: undefined, variant: 1, more: undefined })), null, 1))
    }
  } finally {
    const problems = server.takeProblems()
    if (problems.length) console.log(`UniversalAdmin logged ${problems.length} problem(s):\n${problems.join('\n')}`)
    await server.stop()
  }
}

function onePerId (pages, ids) {
  return ids.map(id => pages.find(page => page.id === id)).filter(Boolean)
}

function save (language, part, { pages, forms }) {
  const folder = join(out, language)
  mkdirSync(folder, { recursive: true })
  writeFileSync(join(folder, `${part}.json`), JSON.stringify({ pages, forms }, null, 1))
}
