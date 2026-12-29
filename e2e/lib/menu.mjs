// The chest menu a player has open, and the form (Paper dialog) in front of it.

import minecraft from 'minecraft-protocol'
import nbt from 'prismarine-nbt'
import { plainText } from './component.mjs'
import { appearsIn, equals, t } from './texts.mjs'
import { sleep, until } from './wait.mjs'

const { createSerializer } = minecraft

/**
 * The plugin swallows a second click within 150 ms of the one before (its double-click guard), counted from when the
 * server got to that one. On a server that hung for a moment this is long after the click was sent: the pause counts
 * from the last answer, too.
 */
const BETWEEN_CLICKS = 200

export class Menu {
  constructor (player) {
    this.player = player
    this.clicked = 0
    this.answered = 0
    this.filled = false
  }

  /** The title of a page comes first, its items in a packet of their own. */
  listen (client) {
    client.on('open_window', () => { this.filled = false })
    client.on('window_items', ({ windowId }) => {
      if (windowId === 0) return
      this.filled = true
      this.answered = Date.now()
    })
  }

  get #window () { return this.player.online ? this.player.bot.currentWindow : null }

  get isOpen () { return Boolean(this.#window) }

  get title () { return this.#window ? plainText(this.#window.title) : null }

  /** Every item in the menu: {slot, name, lore, type, count}. Panes without a text are left out. */
  get items () {
    const window = this.#window
    if (!window) return []
    return window.slots.slice(0, window.inventoryStart).map((item, slot) => item && describe(item, slot))
      .filter(item => item && item.name.trim())
  }

  get names () { return this.items.map(item => item.name) }

  /** Every text on the page. */
  get texts () { return [this.title, ...this.items.flatMap(item => [item.name, ...item.lore])] }

  /** The first item called `name` (the whole name; a RegExp only has to be found in it), or undefined. */
  item (name) { return this.items.find(item => equals(name, item.name)) }

  /** Waits for a page with this title that has finished loading. */
  async shown (title, { timeout } = {}) {
    await until(() => this.isOpen && this.filled && appearsIn(title, this.title) && !this.item(t('gui.loading')),
      { timeout, message: () => `${this.player.name} to see the page "${title}". ${this}` })
    return this
  }

  /** Waits for an item and returns it. `where` narrows it down further, e.g. to one with a certain lore. */
  async find (name, where = () => true, { timeout } = {}) {
    return until(() => this.items.find(item => equals(name, item.name) && where(item)),
      { timeout, message: () => `the item "${name}" for ${this.player.name}. ${this}` })
  }

  /** Waits until there is no such item (any more). */
  async gone (name) {
    await until(() => this.isOpen && !this.item(name), { message: () => `"${name}" to disappear for ${this.player.name}. ${this}` })
  }

  /** Clicks an item by name (waiting for it first). */
  async click (name, { right = false, shift = false, where } = {}) {
    const item = await this.find(name, where)
    await this.clickSlot(item.slot, { right, shift })
    return item
  }

  /** Clicks an item by name and waits for the page it leads to. */
  async open (name, title, options) {
    await this.click(name, options)
    return this.shown(title)
  }

  /**
   * A bare click on a slot of the open window, without predicting its result: the server
   * answers with what really happened. `mode` is the protocol's (0 click, 1 shift click ...),
   * `hurry` leaves out the pause the plugin's buttons need between two clicks.
   */
  async clickSlot (slot, { right = false, shift = false, mode = shift ? 1 : 0, hurry = false } = {}) {
    if (!hurry) await sleep(Math.max(0, Math.max(this.clicked, this.answered) + BETWEEN_CLICKS - Date.now()))
    this.clicked = Date.now()
    this.player.bot._client.write('window_click', windowClick(this.#window.id, slot, right, mode))
  }

  async close () {
    if (this.#window) this.player.bot.closeWindow(this.#window)
    await until(() => !this.isOpen, { message: () => `the menu to close. ${this}` })
  }

  toString () {
    if (!this.isOpen) return `No menu is open${this.player.online ? '' : ` - ${this.player.name} is not connected (${this.player.refused})`}.`
    return `Open: "${this.title}" with\n${this.items.map(({ slot, name, lore }) => `    ${slot}: ${[name, ...lore].join(' | ')}`).join('\n')}\n  ${this.player.name} last saw:\n${this.player.transcript(-5)}`
  }
}

/** The packet of a click; saying that nothing changed makes the server send what did. */
export function windowClick (windowId, slot, right, mode) {
  return { windowId, stateId: 0, slot, mouseButton: right ? 1 : 0, mode, changedSlots: [], cursorItem: undefined }
}

function describe (item, slot) {
  const name = item.customName === null || item.customName === undefined ? '' : plainText(item.customName)
  return { slot, name, lore: loreLines(item.customLore), type: item.name, count: item.count }
}

function loreLines (lore) {
  if (!lore) return []
  return Array.isArray(lore) ? lore.map(plainText) : [plainText(lore)]
}

/** An open Paper dialog: text fields, sliders, checkboxes and option buttons, answered all at once. */
export class Form {
  constructor (player, packet) {
    this.player = player
    const data = packet.dialog.data
    const { title, body, inputs, yes, no } = nbt.simplify(data)
    this.title = plainText(title)
    this.body = [body ?? []].flat().map(part => plainText(part.contents))
    this.inputs = [inputs ?? []].flat()
    /** Every text on the form. */
    this.texts = [this.title, ...this.body, ...this.inputs.flatMap(input =>
      [input.label, ...(input.options ?? []).map(option => option.display)].map(plainText)),
    ...[yes, no].map(button => plainText(button.label))].filter(Boolean)
    // With their types: what a button sends along has to go back exactly as it came.
    this.submitButton = data.value.yes.value
    this.cancelButton = data.value.no.value
  }

  /** Fills in `values` by input key - what is left out keeps its initial value - and presses the first button. */
  submit (values = {}) {
    const unknown = Object.keys(values).filter(key => !this.inputs.some(input => input.key === key))
    if (unknown.length) throw new Error(`The form "${this.title}" has no input ${unknown.join(', ')}. ${this}`)
    this.#press(this.submitButton, values)
  }

  cancel () { this.#press(this.cancelButton) }

  #press (button, values = {}) {
    const { id, additions } = button.action.value
    const payload = { ...additions?.value }
    for (const input of this.inputs) payload[input.key] = answer(input, values[input.key])
    this.player.form = null
    sendClickAction(this.player.bot._client, id.value, payload)
  }

  toString () {
    return `Form "${this.title}" with ${this.inputs.map(input => `${input.key} (${input.type})`).join(', ') || 'no inputs'}`
  }
}

/** What the game sends for a button of a dialog, or for one in the chat that runs no command. */
export function sendClickAction (client, id, payload) {
  client.writeRaw(clickAction(client.version, id, nbt.comp(payload)))
}

/**
 * The answer to a dialog, or the click on a text with an answer of its own, as the game sends it. The client library
 * knows the packet, but writes "there is a payload" (one byte) where the game writes the payload's length.
 */
function clickAction (version, id, payload) {
  const packet = createSerializer({ state: 'play', isServer: false, version })
    .createPacketBuffer({ name: 'custom_click_action', params: { id, nbt: undefined } })
  const content = nbt.writeUncompressed(payload)
  // An NBT tag in a packet has no name: skip the two bytes of its empty name.
  const unnamed = Buffer.concat([content.subarray(0, 1), content.subarray(3)])
  return Buffer.concat([packet.subarray(0, packet.length - 1), varint(unnamed.length), unnamed])
}

function varint (value) {
  const bytes = []
  for (; value > 0x7f; value >>>= 7) bytes.push((value & 0x7f) | 0x80)
  return Buffer.from([...bytes, value])
}

function answer (input, value) {
  switch (input.type.replace('minecraft:', '')) {
    case 'boolean': return nbt.byte((value ?? Boolean(input.initial)) ? 1 : 0)
    case 'number_range': return nbt.float(value ?? input.initial ?? (input.start + input.end) / 2)
    case 'single_option': {
      const options = input.options.map(option => typeof option === 'string' ? { id: option } : option)
      const chosen = value ?? (options.find(option => option.initial) ?? options[0]).id
      if (!options.some(option => option.id === chosen)) {
        throw new Error(`${input.key} offers ${options.map(option => option.id).join(', ')} - not ${chosen}`)
      }
      return nbt.string(chosen)
    }
    default: return nbt.string(value ?? opensWith(input))
  }
}

/** What is in a text field at first: the game leaves it empty if the text has more lines than the field allows. */
function opensWith ({ initial = '', multiline }) {
  return initial.split('\n').length > (multiline?.max_lines ?? Infinity) ? '' : initial
}
