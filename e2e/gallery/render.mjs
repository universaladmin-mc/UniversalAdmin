// Draws the pages as they were read into one HTML file, and that file into pictures.

import { existsSync, mkdirSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { pathToFileURL } from 'node:url'
import { Browser } from './browser.mjs'
import { plain } from './capture.mjs'

const WIDTH = 1500
/** Pictures are filled up to this height, so that they can be read at their normal size. */
const HEIGHT = 1500
const COLUMN = 350
const CHEST = 684

/** Everything of one language, in the order it is shown: groups of pages and forms, by module. */
export function groups (folder) {
  const { pages, forms } = JSON.parse(readFileSync(join(folder, 'network.json'), 'utf8'))
  const extra = existsSync(join(folder, 'extra.json')) ? JSON.parse(readFileSync(join(folder, 'extra.json'), 'utf8')) : []
  const module = page => {
    if (!page.id.startsWith('core:internal.')) return page.id.replace(/^core:/, '').split('.')[0]
    // A dialog belongs to the page that opened it.
    // They were found in this order, so whoever opened it has a lower number.
    const from = pages.find(other => other.number < page.number && other.edges.some(edge => edge.to === page.number)) ??
      pages.find(other => other.number < page.number && other.number === forms.find(form => form.submitted?.to === page.number)?.openedFrom)
    return from ? module(from) : 'internal'
  }
  const found = new Map()
  const group = name => found.get(name) ?? found.set(name, { name, pages: [], forms: [] }).get(name)
  for (const page of pages) group(module(page)).pages.push(page)
  for (const form of forms) {
    const from = pages.find(page => page.number === form.openedFrom)
    group(from ? module(from) : 'internal').forms.push(form)
  }
  for (const page of extra) group('extra').pages.push(page)
  return { groups: [...found.values()], pages, forms, extra }
}

/** @param {string} folder the folder of one language; gets index.html, json/ and png/ */
export async function render (folder, language) {
  const content = groups(folder)
  rmSync(join(folder, 'json'), { recursive: true, force: true })
  rmSync(join(folder, 'png'), { recursive: true, force: true })
  mkdirSync(join(folder, 'json'))
  mkdirSync(join(folder, 'png'))
  for (const page of [...content.pages, ...content.extra]) writeFileSync(join(folder, 'json', `${fileName(page)}.json`), JSON.stringify(exported(page, content), null, 2))
  for (const form of content.forms) writeFileSync(join(folder, 'json', `${formName(form)}.json`), JSON.stringify({ ...form, title: plain(form.title), titleRich: form.title }, null, 2))
  const file = join(folder, 'index.html')
  writeFileSync(file, html(content, language))

  const browser = await Browser.start()
  if (!browser) {
    console.log('No Chrome, Chromium or Edge found (set CHROME_PATH) - no pictures, only index.html.')
    return
  }
  try {
    await browser.open(pathToFileURL(file).href, WIDTH)
    const cards = await browser.evaluate(`[...document.querySelectorAll('section')].map(section => ({ name: section.id,
      cards: [...section.querySelectorAll('.shot')].map(card => { const { top, bottom } = card.getBoundingClientRect(); return { id: card.id, top: top + scrollY, bottom: bottom + scrollY } }) }))`)
    const index = []
    for (const [position, { name, cards: all }] of cards.entries()) {
      let shot = 0
      for (let first = 0; first < all.length;) {
        let last = first
        while (last + 1 < all.length && all[last + 1].bottom - all[first].top <= HEIGHT) last++
        const picture = `${String(position + 1).padStart(2, '0')}-${name}-${++shot}.png`
        const top = Math.max(0, Math.floor(all[first].top) - 8)
        writeFileSync(join(folder, 'png', picture), await browser.screenshot({ x: 0, y: top, width: WIDTH, height: Math.ceil(all[last].bottom) + 8 - top }))
        index.push({ picture, shows: all.slice(first, last + 1).flatMap(card => card.id.split(' ')) })
        first = last + 1
      }
    }
    writeFileSync(join(folder, 'pictures.json'), JSON.stringify(index, null, 1))
    console.log(`${language}: ${index.length} pictures in ${join(folder, 'png')}`)
  } finally {
    await browser.close()
  }
}

export const fileName = page => `${typeof page.number === 'number' ? String(page.number).padStart(3, '0') : page.number}-${page.id.replace(/^core:/, '').replace(/[^a-z0-9]+/gi, '-')}${page.variant > 1 ? `-${page.variant}` : ''}`
export const formName = form => `form-${String(form.number).padStart(2, '0')}`

function exported (page, { pages }) {
  const { key, edges, items, title, path, ...rest } = page
  return { ...rest, title: plain(title), titleRich: title, reachedBy: ['/admin', ...path.map(step => step.label + (step.right ? ' (right-click)' : '') + (step.answers ? ' (form filled in)' : ''))],
    items: items.map(({ name, lore, ...item }) => ({ ...item, name: plain(name), lore: lore.map(plain), nameRich: name, loreRich: lore })),
    leadsTo: edges?.map(edge => ({ ...edge, ...(typeof edge.to === 'number' && { page: plain(pages.find(other => other.number === edge.to)?.title ?? []) }) })) }
}

// --- HTML ---------------------------------------------------------------------

const GROUP_NAMES = { 'main-menu': 'Main menu', 'audit-log': 'Audit log', backups: 'Inventory backups', extra: 'The same pages in other states' }

function html (content, language) {
  const sections = content.groups.map(group => `<section id="${group.name}"><h2 >${escape(GROUP_NAMES[group.name] ?? group.name[0].toUpperCase() + group.name.slice(1))}</h2>
${group.pages.map(page => pageCard(page, content)).join('\n')}
${rows(group.forms).join('\n')}</section>`)
  return `<!DOCTYPE html>
<html lang="${language}"><head><meta charset="utf-8"><title>UniversalAdmin menus (${language})</title>
<style>${STYLE}</style></head><body>
<header class="top"><h1>UniversalAdmin menus <small>${language}</small></h1>
<p>${content.pages.length} pages and ${content.forms.length} forms, read from a running server. The number on a tile is the slot; a tile without a number has no tooltip.
Dotted underline: a name the player's own game translates - always English here.</p>
<nav>${content.groups.map(group => `<a href="#${group.name}">${escape(GROUP_NAMES[group.name] ?? group.name)} (${group.pages.length + group.forms.length})</a>`).join(' ')}</nav></header>
${sections.join('\n')}
</body></html>
`
}

/** Forms next to each other, three in a row. */
function rows (forms) {
  const result = []
  for (let index = 0; index < forms.length; index += 3) {
    const row = forms.slice(index, index + 3)
    result.push(`<div class="forms shot" id="${row.map(form => `f${form.number}`).join(' ')}">${row.map(formCard).join('')}</div>`)
  }
  return result
}

function pageCard (page, content) {
  const entries = legend(page, content)
  const clicks = page.path.length
  return `<article class="card shot" id="p${page.number}">
<h3><b class="no">${page.number}</b> ${text(page.title)} <code>${escape(page.class)} · ${escape(page.id)}${page.variant > 1 ? ` · look ${page.variant}` : ''}</code></h3>
<p class="path">${page.note ? `${escape(page.note)} ` : ''}/admin${page.path.map(step => ` › ${escape(step.label)}${step.right ? ' (right-click)' : ''}${step.answers ? ' (form filled in)' : ''}`).join('')}
 <i>${clicks} click${clicks === 1 ? '' : 's'}${page.live ? ' · redrawn every second' : ''}${page.editable ? ' · items can be moved' : ''}${page.more ? ` · ${page.more} more look(s) not shown` : ''}</i></p>
${body(page, entries)}</article>`
}

/** The chest on the left, the texts of its items in columns beside and below it - filled so that the card stays low. */
function body (page, entries) {
  const chestHeight = page.rows * 74 + 50
  const heights = entries.map(entry => entry.height)
  const fits = limit => {
    const columns = [limit, limit, limit - chestHeight, limit - chestHeight]
    let column = 0
    let used = 0
    const layout = [[], [], [], []]
    for (const [index, height] of heights.entries()) {
      while (used + height > columns[column] && !(used === 0 && columns[column] > 0 && column > 3)) {
        used = 0
        if (++column === 4) return null
      }
      layout[column].push(entries[index].html)
      used += height
    }
    return layout
  }
  let layout = null
  for (let limit = chestHeight; !layout; limit += 20) layout = fits(limit)
  const [right, far, below, beside] = layout.map(column => `<div class="column">${column.join('')}</div>`)
  return `<div class="body"><div><div class="chest" style="height:${chestHeight - 12}px"><div class="title">${text(page.title, '#404040')}</div><div class="grid">${grid(page)}</div></div>
<div class="columns">${below}${beside}</div></div>${right}${far}</div>`
}

function grid (page) {
  const tiles = []
  for (let slot = 0; slot < page.rows * 9; slot++) {
    const item = page.items.find(candidate => candidate.slot === slot)
    if (!item) {
      tiles.push('<div class="slot"></div>')
      continue
    }
    const pane = /^(.*?)_?stained_glass_pane$/.exec(item.item)
    const colour = pane ? DYES[pane[1]] : tileColour(item.item)
    const label = pane ? '' : item.head ? `Head: ${item.head}` : words(item.item)
    tiles.push(`<div class="slot"><div class="${pane ? 'pane' : 'item'}${item.glint ? ' glint' : ''}${page.buttons.includes(slot) ? ' button' : ''}${item.tooltip === false ? ' mute' : ''}" style="background:${colour};color:${ink(colour)}">` +
      `${item.tooltip === false ? '' : `<b>${slot}</b>`}<span>${escape(label)}</span>${item.count > 1 ? `<i>${item.count}</i>` : ''}</div></div>`)
  }
  return tiles.join('')
}

/** One entry per item with a tooltip; items that say the same share one, and so does the frame every page has. */
function legend (page, content) {
  const entries = []
  const frame = page.items.filter(item => [0, 1, 7, 8].includes(item.slot) && item.tooltip !== false)
  if (frame.length) {
    entries.push({ height: 26 + 16 * Math.floor(frame.length / 4) + (page.back && !page.back.expected ? 32 : 0), html: `<div class="entry frame">${frame.map(item => `<span class="part"><b>${item.slot}</b> ${text(item.name)}</span>`).join(' ')}${page.back && !page.back.expected ? `<div class="wrong">Back does not lead to where this was opened, but ${escape(page.back.closes ? 'closes the menu' : `to: ${page.back.title}`)}</div>` : ''}</div>` })
  }
  const same = new Map()
  for (const item of page.items) {
    if (item.tooltip === false || frame.includes(item)) continue
    const edges = (page.edges ?? []).filter(edge => edge.slot === item.slot)
    const says = JSON.stringify([item.name, item.lore, edges.map(({ slot, ...edge }) => edge)])
    if (same.has(says)) same.get(says).slots.push(item.slot)
    else same.set(says, { slots: [item.slot], item, edges })
  }
  for (const { slots, item, edges } of same.values()) {
    const leads = edges.map(edge => leadsTo(edge, content)).filter(Boolean)
    const lines = [...item.lore, ...leads.map(lead => [{ text: lead }])]
    const height = 14 + 18 + [plain(item.name) + slots.join(', ') + words(item.item)].reduce(wrapped, 0) * 17 +
      lines.reduce((sum, line) => sum + 16 * Math.max(1, Math.ceil(plain(line).length / 50)), 0)
    entries.push({ height, html: `<div class="entry"><b>${slots.join(', ')}</b> <span class="name">${text(item.name)}</span>${plain(item.name).trim() ? '' : '<em>no name</em>'} <small>${escape(words(item.item))}${item.count > 1 ? ` ×${item.count}` : ''}${page.buttons.includes(slots[0]) ? '' : ' · no button'}</small>` +
      `${item.lore.map(line => `<div>${text(line) || '&nbsp;'}</div>`).join('')}${leads.map(lead => `<div class="lead">${escape(lead)}</div>`).join('')}</div>` })
  }
  return entries
}

const wrapped = (sum, line) => sum + Math.floor(line.length / 46)

function leadsTo (edge, { pages }) {
  const click = edge.right ? 'right-click ' : ''
  const target = edge.to && pages.find(page => page.number === edge.to)
  const acts = edge.actions?.map(action => action.replace(/^core:/, '')).join(', ')
  if (edge.form) return `${click}→ form ${edge.form}`
  if (acts) return `${click}→ acts at once: ${acts}`
  if (target) return `${click}→ ${edge.like ? `${edge.like === true ? '' : `${edge.like}, `}looks like ` : ''}${edge.to} ${plain(target.title)}${edge.inPlace ? ' (changes this page)' : ''}`
  if (edge.again) return `${click}→ another page like this`
  if (edge.closes) return `${click}→ closes the menu`
  if (edge.says) return `${click}→ says: ${edge.says.at(-1)}`
  return null
}

function formCard (form) {
  const field = ({ type, label, initial, options, from, to, step, maxLength, lines }) => {
    const name = `<div class="label">${text(label) || '<em>no label</em>'}</div>`
    if (type === 'single_option') return `${name}<div class="input">◂ ${text((options.find(option => option.initial) ?? options[0]).text)} ▸</div><div class="options">${options.map(option => text(option.text)).join(' · ')}</div>`
    if (type === 'boolean') return `<div class="label">${initial ? '☑' : '☐'} ${text(label)}</div>`
    if (type === 'number_range') return `${name}<div class="input">${initial ?? ''} <small>slider ${from} – ${to}${step ? `, step ${step}` : ''}</small></div>`
    return `${name}<div class="input"${lines ? ` style="min-height:${lines * 17}px"` : ''}>${escape(initial ?? '')}&nbsp;<small>text, up to ${maxLength ?? 32}</small></div>`
  }
  return `<article class="form"><h3><b class="no">form ${form.number}</b></h3>
<p class="path">/admin${form.path.map(step => ` › ${escape(step.label)}`).join('')}</p>
<div class="dialog"><h4>${text(form.title)}</h4>${form.text.map(line => `<p>${text(line)}</p>`).join('')}${form.fields.map(field).join('')}
<div class="choices">${form.buttons.map(label => `<span>${text(label)}</span>`).join('')}</div></div>
${form.submitted ? `<p class="path">${escape(submitted(form.submitted))}</p>` : ''}</article>`
}

const submitted = after => `First button: ${after.actions ? `acts at once: ${after.actions.map(action => action.replace(/^core:/, '')).join(', ')}` : after.to ? `→ ${after.to}` : after.form ? '→ another form' : after.says ? `says: ${after.says.at(-1)}` : 'back to the page'}`

// --- Colours -------------------------------------------------------------------

const COLOURS = {
  black: '#000000', dark_blue: '#0000AA', dark_green: '#00AA00', dark_aqua: '#00AAAA', dark_red: '#AA0000', dark_purple: '#AA00AA', gold: '#FFAA00', gray: '#AAAAAA',
  dark_gray: '#555555', blue: '#5555FF', green: '#55FF55', aqua: '#55FFFF', red: '#FF5555', light_purple: '#FF55FF', yellow: '#FFFF55', white: '#FFFFFF'
}
const DYES = {
  white: '#e9ecec', orange: '#f07613', magenta: '#bd44b3', light_blue: '#3aafd9', yellow: '#f8c527', lime: '#70b919', pink: '#ed8dac', gray: '#4c5358', light_gray: '#9d9d97',
  cyan: '#158991', purple: '#792aac', blue: '#35399d', brown: '#724728', green: '#546d1b', red: '#b02e26', black: '#1b1c21'
}
/** Roughly what an item looks like, by a part of its name; the first one found counts. */
const TILES = Object.entries({
  player_head: '#c69676', barrier: '#d9342b', redstone: '#c81e10', emerald: '#2ecc62', diamond: '#5decd9', netherite: '#4d494d', nether_star: '#dfe8c8', golden: '#f5d13d', gold: '#f5d13d', iron: '#d8d8d8',
  ender_pearl: '#2c7a6b', ender_eye: '#4f9a72', ender_chest: '#253a3c', book: '#8a5a32', paper: '#eeeeea', map: '#d8cb9a', name_tag: '#c9b27c', compass: '#8f8f96', clock: '#e8c34a', bell: '#f2c63c',
  potion: '#c14ad0', milk: '#f0f0ee', lava: '#e8691b', water: '#3a6fe0', bucket: '#c3c6c9', beacon: '#7ae3df', ice: '#8fb8f5', command_block: '#c58a62', spawner: '#25323f', leather: '#9b5c36',
  chest: '#a8742c', sign: '#b0905a', oak: '#b0905a', hopper: '#4b4b50', anvil: '#57575a', cobble: '#8a8a8a', stone: '#8d8d8d', quartz: '#ece6df', sword: '#a9c9c9', torch: '#e5a93a', bread: '#c6913f',
  beef: '#86452c', apple: '#d8332b', slime: '#7fc668', feather: '#eef0f0', armor_stand: '#a4834f', bed: '#b02e26', sunflower: '#f6c72c', firework: '#d3524a', brewing: '#8a8266', fishing: '#9a7b4d',
  note_block: '#7a4f37', jukebox: '#7a4f37', white: DYES.white, light_blue: DYES.light_blue, light_gray: DYES.light_gray, orange: DYES.orange, magenta: DYES.magenta, yellow: DYES.yellow, lime: DYES.lime,
  pink: DYES.pink, gray: DYES.gray, cyan: DYES.cyan, purple: DYES.purple, blue: DYES.blue, brown: DYES.brown, green: DYES.green, red: DYES.red, black: DYES.black
})

const tileColour = item => TILES.find(([part]) => item.includes(part))?.[1] ?? '#b9b2a4'

function ink (colour) {
  const [red, green, blue] = [1, 3, 5].map(at => parseInt(colour.slice(at, at + 2), 16))
  return red * 0.3 + green * 0.59 + blue * 0.11 > 130 ? '#111' : '#fff'
}

const words = item => item.split('_').map(word => word[0].toUpperCase() + word.slice(1)).join(' ')
const escape = value => String(value).replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;')

function text (pieces, fallback = '#FFFFFF') {
  return pieces.map(piece => {
    const style = [`color:${COLOURS[piece.color] ?? piece.color ?? fallback}`]
    if (piece.bold) style.push('font-weight:700')
    if (piece.italic) style.push('font-style:italic')
    if (piece.strikethrough) style.push('text-decoration:line-through')
    else if (piece.game) style.push('text-decoration:underline dotted 1px')
    else if (piece.underlined) style.push('text-decoration:underline')
    return `<span style="${style.join(';')}">${escape(piece.text)}</span>`
  }).join('')
}

const STYLE = `
* { box-sizing: border-box }
body { margin: 0; width: ${WIDTH}px; background: #d9dbe1; color: #17181c; font: 13px/16px "Segoe UI", Roboto, "Noto Sans", Arial, sans-serif }
.top, h2 { padding: 0 20px } h1 { font-size: 26px; line-height: 32px; margin: 16px 0 6px } nav a { margin-right: 10px } h2 { font-size: 21px; line-height: 28px; margin: 22px 0 6px }
.card { margin: 8px 12px; padding: 10px 12px 12px; background: #f6f6f8; border-radius: 8px }
.card h3, .form h3 { margin: 0; font-size: 17px; line-height: 24px }
.card h3 span { background: #2b2b31; padding: 1px 0 } .card h3 span:first-of-type { padding-left: 7px; border-radius: 4px 0 0 4px } .card h3 span:last-of-type { padding-right: 7px; border-radius: 0 4px 4px 0 }
.no { display: inline-block; background: #17181c; color: #fff; border-radius: 4px; padding: 0 8px; margin-right: 4px }
code { font: 12px/16px Consolas, monospace; color: #55565e; margin-left: 8px; font-weight: 400 }
.path { margin: 4px 0 8px; font-size: 13px; color: #33343b } .path i { color: #75767f; margin-left: 8px }
.body { display: flex; gap: 10px } .columns { display: flex; gap: 10px; width: ${CHEST}px } .columns .column { width: ${(CHEST - 10) / 2}px } .column { width: ${COLUMN + 16}px; flex: none }
.chest { width: ${CHEST}px; padding: 6px 9px; background: #c6c6c6; border: 3px solid; border-color: #fff #555 #555 #fff; border-radius: 5px; margin-bottom: 10px }
.title { height: 26px; font-size: 16px; line-height: 22px; padding-left: 2px } .grid { display: grid; grid-template-columns: repeat(9, 74px) }
.slot { width: 73px; height: 73px; background: #8b8b8b; border: 2px solid; border-color: #373737 #fff #fff #373737; padding: 2px }
.item, .pane { position: relative; width: 100%; height: 100%; border-radius: 3px; border: 1px solid #0005; padding: 15px 2px 0; font-size: 11px; line-height: 12px; text-align: center; overflow: hidden; overflow-wrap: anywhere }
.pane { box-shadow: inset 0 0 0 5px #ffffff26 } .mute { opacity: .92 }
.item b, .pane b { position: absolute; top: 1px; left: 3px; font-size: 12px; line-height: 13px } .pane b { background: #0008; color: #fff; padding: 0 4px; border-radius: 3px; top: 2px; left: 2px }
.item i, .pane i { position: absolute; bottom: 1px; right: 3px; font: 700 13px/14px Consolas, monospace }
.glint { box-shadow: inset 0 0 0 3px #b36bff } .button { outline: 1px solid #fff }
.entry { background: #170b1c; border: 1px solid #33105e; border-radius: 4px; color: #fff; padding: 4px 8px 5px; margin-bottom: 5px; overflow-wrap: anywhere }
.entry b { display: inline-block; background: #4b4b55; border-radius: 3px; padding: 0 5px; font-size: 12px } .entry .name { font-size: 14px; line-height: 17px } .entry small { color: #8f8f9c; font-size: 11px; margin-left: 4px }
.entry em { color: #ff9b9b } .lead { color: #9ec5ff; font-size: 12px } .part { white-space: nowrap; margin-right: 8px } .wrong { color: #ffb0b0; font-size: 12px }
.forms { display: flex; gap: 10px; margin: 8px 12px; align-items: stretch } .form { width: 485px; padding: 10px 12px; background: #f6f6f8; border-radius: 8px }
.dialog { background: #2c2c34; color: #fff; border-radius: 6px; padding: 10px 14px } .dialog h4 { text-align: center; margin: 0 0 8px; font-size: 16px; line-height: 20px } .dialog p { text-align: center; margin: 0 0 8px }
.label { margin-top: 8px } .input { background: #000; border: 1px solid #a0a0a0; padding: 4px 8px; margin-top: 3px } .input small { color: #8f8f9c; float: right } .options { color: #b9b9c4; font-size: 12px; margin-top: 3px }
.choices { display: flex; gap: 10px; margin-top: 12px } .choices span { flex: 1; text-align: center } .choices > span { background: #6b6b6b; border: 1px solid #000; padding: 4px }
`
