// The way through the menus as text: which page leads where, how far it is from /admin, and what is odd about it.

import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { ROOT } from '../lib/config.mjs'
import { plain } from './capture.mjs'

const WIDEST = 80

/** Pages nobody can open, and why. */
const NOT_FOR_EYES = {
  PlaceholderGuiPage: 'stands in for a module without a page of its own; no module uses it now',
  PlayerBrowserHomePage: 'registered, but nothing opens it: "Players" in the main menu leads to the online list'
}

export function writeMap (out, languages) {
  const language = languages[0]
  const { pages, forms } = JSON.parse(readFileSync(join(out, language, 'network.json'), 'utf8'))
  const extraFile = join(out, language, 'extra.json')
  const extra = existsSync(extraFile) ? JSON.parse(readFileSync(extraFile, 'utf8')) : []
  const picturesFile = join(out, language, 'pictures.json')
  const pictures = existsSync(picturesFile) ? JSON.parse(readFileSync(picturesFile, 'utf8')) : []
  const picture = id => pictures.find(({ shows }) => shows.includes(id))?.picture ?? '-'

  const kinds = new Map()
  for (const page of pages) {
    const id = kindOf(page)
    const kind = kinds.get(id) ?? { id, class: page.class, title: plain(page.title), looks: [], from: new Set(), to: new Set(), clicks: Infinity }
    kind.looks.push(page)
    kind.clicks = Math.min(kind.clicks, page.path.reduce((sum, step) => sum + (step.answers ? 2 : 1), 0))
    kinds.set(id, kind)
  }
  const kind = number => kinds.get(kindOf(pages[number - 1]))
  const link = (from, to) => {
    if (from === to) return
    from.to.add(to)
    to.from.add(from)
  }
  for (const page of pages) for (const edge of page.edges) if (edge.to) link(kind(page.number), kind(edge.to))
  for (const form of forms) if (form.submitted?.to) link(kind(form.openedFrom), kind(form.submitted.to))

  const all = [...kinds.values()].sort((a, b) => a.clicks - b.clicks)
  const name = found => `**${escape(found.title)}** (${found.looks.map(page => page.number).join(', ')})`
  const list = (entries, empty = 'none') => entries.length ? entries.map(entry => `- ${entry}`).join('\n') : `- ${empty}`
  const acting = pages.flatMap(page => page.edges.filter(edge => edge.actions).map(edge => ({ page, edge })))
  const reached = new Set([...pages, ...extra].map(page => page.class.split('$')[0]))
  const missing = pageClasses().filter(({ name }) => !reached.has(name))

  writeFileSync(join(out, 'map.md'), `# The way through the menus

Read by clicking from \`/admin\` as an operator, in network mode. Numbers are the ones on the pictures; "looks" are the
same page with other buttons or states. A page called by several buttons counts its shortest way.

- ${kinds.size} different pages in ${pages.length} looks, ${forms.length} forms
- farthest page: ${all.at(-1).clicks} clicks; ${[0, 1, 2, 3, 4, 5, 6, 7, 8].map(clicks => [clicks, all.filter(found => found.clicks === clicks).length]).filter(([, count]) => count).map(([clicks, count]) => `${clicks} clicks: ${count}`).join(' · ')}

## Pages

| Page (numbers) | Class | Clicks | Picture | Opened from | Leads to |
|---|---|---|---|---|---|
${all.map(found => `| ${name(found)} | ${found.class}<br>\`${found.looks[0].id}\` | ${found.clicks} | ${[...new Set(found.looks.map(page => picture(`p${page.number}`)))].join('<br>')} | ${[...found.from].map(from => escape(from.title)).join(', ') || '`/admin`'} | ${[...found.to].map(to => escape(to.title)).join(', ') || '-'} |`).join('\n')}

## Pages with more than one way in

${list(all.filter(found => found.from.size > 1).sort((a, b) => b.from.size - a.from.size).map(found => `${name(found)}: ${[...found.from].map(from => from.title).join(', ')}`))}

## Dead ends: no "back" button

${list(pages.filter(page => page.path.length && !page.items.some(item => item.slot === 0 && item.tooltip !== false)).map(page => `${page.number} ${plain(page.title)} (${page.class})`))}

## "Back" leads somewhere else than where the page was opened

${list(pages.filter(page => page.back && !page.back.expected).map(page => `${page.number} ${plain(page.title)}, opened by ${way(page.path)}: ${page.back.closes ? 'closes the menu' : `to "${page.back.title}"`}`))}

## Pages that could not be opened a second time

What they are about was gone by then (cleared, moved up in its list), so their buttons were not tried.

${list(pages.filter(page => page.unreachable).map(page => `${page.number} ${plain(page.title)} (${page.class})`))}

## Pages that lead nowhere else

${list(all.filter(found => found.to.size === 0).map(name))}

## Buttons that act at once, without a confirmation

The crawler was refused every one of these actions, so nothing changed while it looked.

${list([...grouped(acting)].map(([what, numbers]) => `${what} - on ${numbers.join(', ')}`))}

## Buttons that do nothing one could see

Reported when the page looked the same afterwards, no action ran and nothing was said in the chat. Entries of a list that
only show something are among them.

${list(pages.flatMap(page => page.edges.filter(edge => edge.nothing && !edge.says && page.buttons.includes(edge.slot)).map(edge => `${page.number} ${plain(page.title)} (${page.class}): slot ${edge.slot} "${edge.label}"${edge.right ? ' (right-click)' : ''}`)))}

## Buttons that close the menu

${list(pages.flatMap(page => page.edges.filter(edge => edge.closes).map(edge => `${page.number} ${plain(page.title)}: "${edge.label}"${edge.says ? ` - says "${edge.says.at(-1)}"` : ''}`)))}

## Texts wider than the screen

The game does not wrap the lines of a tooltip. From about ${WIDEST} characters on, a line does not fit a full-HD screen at the
largest menu size.

${languages.map(language => `${language}:\n\n${list(wide(out, language))}`).join('\n\n')}

## Forms

| Form | Title | Opened from | Fields | First button |
|---|---|---|---|---|
${forms.map(form => `| ${form.number} | ${escape(plain(form.title))} | ${way(form.path)} | ${form.fields.map(field => `${escape(plain(field.label) || field.key)} (${field.type})`).join(', ') || '-'} | ${form.submitted?.actions?.join(', ') ?? (form.submitted?.to ? `opens ${form.submitted.to}` : form.submitted?.says?.at(-1) ?? '-')} |`).join('\n')}

## Page classes that were not reached

${list(missing.map(({ name, file }) => `\`${name}\` (${file}): ${NOT_FOR_EYES[name] ?? 'not found by clicking - a new page needs something to show in e2e/gallery/content.mjs'}`))}
`)
  if (missing.length) console.log(`Not reached: ${missing.map(({ name }) => name).join(', ')}`)
}

/** Dialogs share one class and one id; there it is the title that tells them apart. */
function kindOf (page) {
  return page.id.startsWith('core:internal.') ? `${page.id}|${plain(page.title)}` : page.id
}

/** Every line of a tooltip that is too long, with the pages it is on. */
function wide (out, language) {
  const lines = new Map()
  for (const page of JSON.parse(readFileSync(join(out, language, 'network.json'), 'utf8')).pages) {
    for (const line of page.items.flatMap(item => [item.name, ...item.lore]).map(plain)) {
      if (line.length >= WIDEST) lines.set(line, [...new Set([...(lines.get(line) ?? []), page.number])])
    }
  }
  return [...lines].map(([line, numbers]) => `${line.length} characters, on ${numbers.join(', ')}: ${escape(line)}`)
}

/** The same button on several pages is one line. */
function grouped (found) {
  const lines = new Map()
  for (const { page, edge } of found) {
    const what = `${page.class}: "${edge.label}"${edge.right ? ' (right-click)' : ''} runs \`${edge.actions.join('`, `')}\``
    lines.set(what, [...new Set([...(lines.get(what) ?? []), page.number])])
  }
  return lines
}

const way = path => ['/admin', ...path.map(step => escape(step.label) + (step.answers ? ' (form)' : ''))].join(' › ')
const escape = value => value.replaceAll('|', '\\|')

/** Every class in the sources that is a page of its own. */
function pageClasses () {
  return ['src/main/java', 'api/src/main/java'].flatMap(root => readdirSync(join(ROOT, root), { recursive: true })
    .filter(file => /Page\.java$/.test(file))
    .map(file => ({ file: `${root}/${file.replaceAll('\\', '/')}`, name: file.replace(/^.*[\\/]|\.java$/g, '') }))
    .filter(({ file, name }) => new RegExp(`(?<!abstract )class ${name}\\b[^{]*\\b(?:Abstract\\w*Page|GuiPage)\\b`).test(readFileSync(join(ROOT, file), 'utf8'))))
}
