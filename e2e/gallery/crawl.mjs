// Walks through the menus: clicks every button of every page once, breadth first, and writes down what it saw.
// The server's gallery plugin sees to it that no click changes anything (see plugin/).

import { appearsIn } from '../lib/texts.mjs'
import { sleep, until } from '../lib/wait.mjs'
import { NAMES } from './content.mjs'
import { form as readForm, plain, rich, slots } from './capture.mjs'

/** The buttons every page has at the same place; where "back" leads is checked for every page. */
const BACK = 0
const HOME = 1
const REFRESH = 7
const CLOSE = 8
const PREVIOUS = 48
const CHROME = new Set([BACK, HOME, REFRESH, CLOSE])

/** How many looks of one page are kept - a list with and without entries, a report open and closed. */
const VARIANTS = 5
/** Pages where every look is one of its own, and the lists that lead to them. */
const EVERY_VARIANT = new Set(['core:settings.section'])
const EVERY_ENTRY = new Set(['core:settings.home', 'core:worlds.home'])
/** How many entries of a list are opened: one of each kind, but no more than this. */
const ENTRIES = 8
/** Pages that show somebody's items as buttons: one item of each kind is enough here, too. */
const ITEMS = new Set(['core:backups.detail'])
/** On a confirmation only "cancel" is clicked. */
const CONFIRMATION = 'core:internal.confirmation'
const CANCEL = 15

/** What is typed into the fields of a form before it is sent off, by the page it was opened from. */
const ANSWERS = {
  'core:players.online': { value: 'Tom' },
  'core:players.offline': { value: 'Ma' },
  'core:whitelist.add': { value: 'an', reason: 'Friend of the team', notes: 'Knows the rules', expiration: '30d' }
}

export class Crawler {
  /**
   * @param server the running GalleryServer
   * @param player the client that looks
   * @param text t() or de(), whatever the client's language is
   * @param {{depth?: number, only?: string[]}} options `only` pages with one of these ids are looked at
   */
  constructor (server, player, text, { depth = Infinity, only } = {}) {
    Object.assign(this, { server, player, text, depth, only })
    this.pages = []
    this.forms = []
    this.byKey = new Map()
    this.asked = 0
    this.clicks = 0
    this.packet = null
    player.bot._client.on('show_dialog', packet => { this.packet = packet })
  }

  get menu () { return this.player.menu }

  // --- Looking ---------------------------------------------------------------

  /** What is on the screen now: {page} (null: no menu) or {form}. */
  async look () {
    let page
    await until(async () => {
      page = await this.server.gallery('page', this.player.name, ++this.asked)
      if (this.player.form) return true
      if (!page) {
        // A form closes the menu before it comes itself.
        if (this.menu.isOpen) return false
        await this.server.tick()
        return !this.player.form && !this.menu.isOpen
      }
      if (!this.menu.isOpen || !this.menu.filled || this.menu.item(this.text('gui.loading'))) return false
      // Nothing was drawn between the question and the answer.
      const seen = JSON.stringify(this.#snapshot())
      const again = await this.server.gallery('page', this.player.name, ++this.asked)
      return again?.view === page.view && JSON.stringify(this.#snapshot()) === seen
    }, { timeout: 15_000, message: () => `a page to be drawn. ${this.menu}` })
    if (this.player.form) return { form: readForm(this.packet) }
    return { page: page && this.#page(page) }
  }

  #snapshot () {
    const window = this.player.bot.currentWindow
    return window && { title: window.title, slots: slots(window) }
  }

  #page (answer) {
    const { title, slots: items } = this.#snapshot()
    const page = {
      id: answer.id,
      class: answer.class,
      title: rich(title),
      rows: this.player.bot.currentWindow.inventoryStart / 9,
      live: answer.live,
      editable: answer.editable,
      items,
      buttons: answer.buttons.filter(slot => items.some(item => item.slot === slot))
    }
    page.list = items.some(item => item.slot === 49 && appearsIn(this.text('gui.page-indicator'), plain(item.name)))
    page.key = this.#key(page)
    return page
  }

  /** Two pages with the same key look the same but for names and numbers. */
  #key (page) {
    const shape = pieces => plain(pieces).replaceAll(this.#names(), '@').replace(/\d+/g, '#')
    const visible = page.items.filter(item => item.tooltip !== false && item.slot !== REFRESH && item.slot !== 4)
    const parts = page.live
      // Its values change while one looks, and with them the colours.
      ? visible.filter(item => page.buttons.includes(item.slot)).map(item => shape(item.name))
      : page.list
      ? visible.map(item => item.slot >= 45 || item.slot < 9 ? item.item + shape(item.name) : 'entry')
      : page.editable
        ? ['editable']
        : visible.map(item => item.item + shape(item.name))
    return [page.id, shape(page.title), ...new Set(parts)].join('|')
  }

  #names () {
    this.names ??= new RegExp([...NAMES, 'world_the_end', 'world_nether', 'world', 'event'].sort((a, b) => b.length - a.length)
      .map(name => name.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')).join('|'), 'g')
    return this.names
  }

  // --- Moving ------------------------------------------------------------------

  async start () {
    if (this.player.form) {
      this.player.form.cancel()
      await sleep(150)
    }
    if (this.menu.isOpen) await this.menu.close()
    this.player.form = null
    // Closing and typing within one tick is faster than anybody is, and the server may do the command first.
    await this.server.tick()
    this.player.say('/admin')
    await until(() => this.menu.isOpen && this.menu.filled, { message: () => `the main menu. ${this.menu}` })
    return this.look()
  }

  /** One click (and, if `step` says so, one answered form) - and what is on the screen after it. */
  async step ({ slot, right, answers }) {
    const log = this.server.log.length
    const chat = this.player.now()
    this.clicks++
    this.player.form = null
    await this.menu.clickSlot(slot, { right })
    // Until the click has arrived and the server has gone through whole ticks: a form or an answer may come one later.
    await this.server.tick()
    await this.server.tick()
    let seen = await this.look()
    if (answers && seen.form) {
      this.player.form.submit(answers)
      await this.server.tick()
      await this.server.tick()
      seen = await this.look()
    }
    return {
      ...seen,
      actions: this.server.actions(log),
      messages: this.player.messages.slice(chat).filter(({ position }) => position === 'system').map(({ text }) => text)
    }
  }

  /** From the main menu to the page at the end of `path`; null if the way is not there (any more). */
  async walk (path) {
    let seen = await this.start()
    const labels = []
    for (const step of path) {
      if (!seen.page) return null
      labels.push(plain(seen.page.items.find(item => item.slot === step.slot)?.name ?? []) || step.label)
      seen = await this.step(step)
    }
    return { ...seen, path: path.map((step, index) => ({ ...step, label: labels[index] })) }
  }

  // --- Exploring ---------------------------------------------------------------

  async run () {
    const { page } = await this.start()
    this.#keep(page, [])
    for (let next = 0; next < this.pages.length; next++) {
      const node = this.pages[next]
      if (node.path.length >= this.depth) continue
      await this.#explore(node)
    }
    return this
  }

  /** @returns the page as it is kept, or the one that stands for it when there are enough of its kind */
  #keep (page, path) {
    const known = this.byKey.get(page.key)
    if (known) return known
    if (this.only && path.length && !this.only.includes(page.id)) return null
    const sameKind = this.pages.filter(other => kindOf(other) === kindOf(page))
    if (sameKind.length >= VARIANTS && !EVERY_VARIANT.has(page.id)) {
      sameKind[0].more = (sameKind[0].more ?? 0) + 1
      this.byKey.set(page.key, sameKind[0])
      return sameKind[0]
    }
    const node = { ...page, number: this.pages.length + 1, path, edges: [], variant: sameKind.length + 1 }
    this.pages.push(node)
    this.byKey.set(page.key, node)
    return node
  }

  async #explore (node) {
    for (const { slot, right } of this.#worthAClick(node)) {
      // A list may have moved on since it was kept: what counts is what is there now. And the click before may only
      // now have closed the menu.
      const before = await this.#goTo(node) && ((await this.look()).page ?? (await this.#goTo(node) && (await this.look()).page))
      if (!before) {
        node.unreachable = true
        return
      }
      const item = before.items.find(candidate => candidate.slot === slot) ?? node.items.find(candidate => candidate.slot === slot)
      const edge = { slot, item: item.item, label: plain(item.name), ...(right && { right }) }
      node.edges.push(edge)
      const step = { slot, ...(right && { right }) }
      const seen = await this.step(step)
      this.#note(edge, seen, node)
      if (seen.form) await this.#answer(node, edge, step, seen)
      else if (seen.page) await this.#arrive(node, edge, [...node.path, { ...step, label: edge.label }], seen.page, before)
    }
  }

  #note (edge, seen) {
    if (seen.actions.length) edge.actions = seen.actions
    const said = seen.messages.filter(text => !/^\S+ (?:joined|left) the game/.test(text))
    // After an action it is only the guard that spoke.
    if (said.length && !edge.actions) edge.says = said
    if (!seen.form && !seen.page) edge.closes = true
  }

  async #arrive (node, edge, path, page, before = node) {
    if (page.key === node.key) {
      if (edge.actions) return
      // The next page of a list, the next player: another one of what is already there.
      if (contents(page) !== contents(before)) edge.again = true
      else edge.nothing = true
      return
    }
    const target = this.#keep(page, path)
    if (!target) return
    edge.to = target.number
    // The profile of somebody else, say: it is not drawn, but looks like that one.
    if (plain(target.title) !== plain(page.title)) edge.like = plain(page.title)
    if (target.id === node.id && target.class === node.class && plain(target.title) === plain(node.title)) edge.inPlace = true
    if (target.path === path && !edge.inPlace) await this.#checkBack(node, target)
  }

  /** Whether "back" leads where the page was opened from. */
  async #checkBack (from, page) {
    if (!page.buttons.includes(BACK)) {
      page.back = null
      return
    }
    const seen = await this.step({ slot: BACK })
    page.back = seen.page ? { id: seen.page.id, title: plain(seen.page.title), expected: seen.page.id === from.id && plain(seen.page.title) === plain(from.title) } : { closes: true, expected: false }
  }

  async #answer (node, edge, step, seen) {
    // Every setting has a form called like the setting; one of each sort is enough.
    const title = node.id === 'core:settings.section' ? '' : plain(seen.form.title).replaceAll(this.#names(), '@')
    const kind = `${node.id}|${title}|${node.id === 'core:settings.section' ? '' : seen.form.text.map(plain).join().replaceAll(this.#names(), '@')}|${seen.form.fields.map(field => field.key + field.type).join()}`
    const known = this.forms.find(form => form.kind === kind)
    if (known) {
      edge.form = known.number
      return
    }
    const form = { number: this.forms.length + 1, kind, openedFrom: node.number, path: [...node.path, { ...step, label: edge.label }], ...seen.form }
    this.forms.push(form)
    edge.form = form.number
    // Sent off with something sensible in it, it leads on to a confirmation or a choice.
    const answers = {}
    for (const field of form.fields) {
      if (field.type === 'text' && !field.initial) answers[field.key] = ANSWERS[node.id]?.[field.key] ?? (/duration|time|expir/.test(field.key) ? '7d' : 'Test')
    }
    this.player.form.submit(answers)
    const log = this.server.log.length
    const chat = this.player.now()
    await this.server.tick()
    await this.server.tick()
    const next = await this.look()
    const after = { label: 'submit' }
    this.#note(after, { ...next, actions: this.server.actions(log), messages: this.player.messages.slice(chat).filter(({ position }) => position === 'system').map(({ text }) => text) })
    form.submitted = after
    if (next.form) after.form = true
    else if (next.page) await this.#arrive(node, after, [...node.path, { ...step, label: edge.label, answers }], next.page)
  }

  /** Every button but the frame's; of a list one entry of each kind. */
  #worthAClick (node) {
    if (node.id === CONFIRMATION) return [{ slot: CANCEL }]
    const kinds = new Map()
    const chosen = []
    for (const slot of node.buttons) {
      if (CHROME.has(slot) || (node.list && slot === PREVIOUS)) continue
      const item = node.items.find(candidate => candidate.slot === slot)
      if (!item || !plain(item.name).trim()) continue
      if ((node.list || ITEMS.has(node.id)) && slot >= 9 && slot < 45) {
        const kind = ITEMS.has(node.id) ? item.lore.length : `${item.item}|${item.name[0]?.color}${node.id === 'core:settings.section' ? '' : `|${item.lore.length}`}`
        if (!EVERY_ENTRY.has(node.id) && (kinds.has(kind) || kinds.size >= ENTRIES)) continue
        kinds.set(kind, slot)
      }
      chosen.push({ slot })
      if (item.lore.some(line => /right.?click|rechtsklick/i.test(plain(line)))) chosen.push({ slot, right: true })
    }
    return chosen
  }

  async #goTo (node) {
    // The key leaves names out: the page of another player has the same one.
    const isAt = page => page?.key === node.key && plain(page.title) === plain(node.title)
    if (this.player.form) {
      this.player.form.cancel()
      await this.server.tick()
      await this.server.tick()
    }
    if (!this.player.form && this.menu.isOpen) {
      const seen = await this.look()
      if (isAt(seen.page)) return true
      if (seen.page?.buttons.includes(BACK) && isAt((await this.step({ slot: BACK })).page)) return true
    }
    for (let attempt = 0; attempt < 2; attempt++) {
      const { page } = await this.walk(node.path) ?? {}
      // The same clicks lead to the same page, even if one of its texts went from "good" to "warning" since.
      if (page?.id === node.id && plain(page.title) === plain(node.title)) return true
    }
    return false
  }

  // --- The same way again, in another language ------------------------------------

  /** Walks to every page and form another crawler found; what is not there any more is left out and reported. */
  async retrace (other) {
    this.missing = []
    for (const original of other.pages) {
      const seen = await this.walk(original.path).catch(() => null)
      if (seen?.page?.id !== original.id) {
        this.missing.push(`${original.class} "${plain(original.title)}"`)
        continue
      }
      this.pages.push({ ...original,
        ...seen.page,
        key: original.key,
        path: seen.path,
        // What was said and what it was called was in the other language.
        edges: original.edges.map(({ says, like, ...edge }) => ({ ...edge, ...(like && { like: true }) })) })
    }
    for (const original of other.forms) {
      const seen = await this.walk(original.path).catch(() => null)
      if (seen?.form) this.forms.push({ ...original, ...seen.form, path: seen.path, submitted: { ...original.submitted, ...(original.submitted?.says && { says: ['an error (see the English page)'] }) } })
      else this.missing.push(`form "${plain(original.title)}"`)
    }
    return this
  }
}

/** What a page says, without the numbers: they change on their own. */
function contents (page) {
  return (plain(page.title) + page.items.map(item => `${item.slot}${item.item}${plain(item.name)}`).join('|')).replace(/\d+/g, (digits, at, all) => /[a-z_-]/i.test(all[at - 1] ?? '') ? digits : '#')
}

/** Dialogs share one class and one id; there it is the title that tells them apart. */
export function kindOf (page) {
  if (page.id.startsWith('core:internal.')) return `${page.id}|${plain(page.title)}`
  // The inventory and the ender chest of a backup are two sides of one page.
  return ITEMS.has(page.id) ? `${page.id}|${plain(page.title).replaceAll(new RegExp(NAMES.join('|'), 'g'), '@').replace(/\d+/g, '#')}` : page.id
}
