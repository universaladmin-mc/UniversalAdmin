// A Minecraft client: everything a scenario needs to act and to see what a real player would see.

import mineflayer from 'mineflayer'
import nbt from 'prismarine-nbt'
import { clickIn, plainText } from './component.mjs'
import { Form, Menu, sendClickAction, windowClick } from './menu.mjs'
import { Packets } from './packets.mjs'
import { appearsIn, t } from './texts.mjs'
import { sleep, until } from './wait.mjs'

export class Player {
  constructor (server, name, { language = 'en_us' } = {}) {
    this.server = server
    this.logStart = server.log.length
    this.name = name
    this.language = language
    /** Everything shown to the player: {position: 'chat' | 'system' | 'actionbar' | 'title' | 'subtitle', text, component} */
    this.messages = []
    this.menu = new Menu(this)
    this.form = null
    /** Why the player cannot be on the server (the text on the disconnect screen); null while connected. */
    this.refused = null
    this.online = false
    this.#connect()
  }

  #connect () {
    const bot = this.bot = mineflayer.createBot({
      host: '127.0.0.1',
      port: this.server.port,
      username: this.name,
      auth: 'offline',
      version: process.env.E2E_CLIENT_VERSION,
      viewDistance: 'tiny',
      clientSettings: { locale: this.language, viewDistance: 6 },
      checkTimeoutInterval: 60_000,
      logErrors: false,
      hideErrors: true
    })
    bot.once('inject_allowed', () => { bot.settings.locale = this.language })
    bot.on('message', (message, position) => {
      // A message the server changed comes with the original its writer signed; the game shows the changed one.
      if (position === 'game_info') return
      const shown = message.unsigned ?? message
      this.messages.push({ position, text: shown.toString(), component: shown.json })
    })
    const client = bot._client
    /** Everything the server sent, also what the game does not show. */
    this.packets = new Packets(client)
    this.menu.listen(client)
    client.on('action_bar', packet => this.messages.push({ position: 'actionbar', text: plainText(packet.text) }))
    client.on('set_title_text', packet => this.messages.push({ position: 'title', text: plainText(packet.text) }))
    client.on('set_title_subtitle', packet => this.messages.push({ position: 'subtitle', text: plainText(packet.text) }))
    client.on('show_dialog', packet => { this.form = new Form(this, packet) })
    client.on('clear_dialog', () => { this.form = null })
    bot.once('spawn', () => { this.online = true })
    // Not the bot's own 'kicked': it does not exist yet when a login is refused at once.
    for (const packet of ['disconnect', 'kick_disconnect']) {
      bot._client.on(packet, ({ reason }) => { this.refused = plainText(reason) })
    }
    bot.on('error', error => { this.failure = error })
    bot.once('end', reason => {
      this.online = false
      this.ended = true
      this.refused ??= this.failure ? String(this.failure) : reason
    })
  }

  /** Waits until the player is in the world, or was refused. */
  async connected () {
    const settled = () => until(() => this.online || this.ended, { timeout: 30_000, message: `${this.name} to join` })
    await settled()
    // Windows sometimes hands out a local port that is still in use. The server has not heard of this attempt.
    for (let i = 0; i < 5 && this.failure?.code === 'EADDRINUSE'; i++) {
      Object.assign(this, { failure: null, refused: null, ended: false })
      this.#connect()
      await settled()
    }
    if (this.ended) await this.#reasonFromServer()
    return this
  }

  // --- Chat --------------------------------------------------------------------

  /** Types into the chat line: a message, or a command with its slash. */
  say (text) { this.bot.chat(text) }

  /** Runs a command and waits for a reply with `expected` in it; returns the reply. */
  async run (command, expected, options) {
    const since = this.messages.length
    this.say(command)
    return this.sees(expected, { since, ...options })
  }

  /** The first message after `line`, whatever it says - to compare what two of them are answered. */
  async replyTo (line) {
    const since = this.now()
    this.say(line)
    // A few seconds after they have joined, staff are told about the menu and about problems of the server.
    const first = () => this.messages.slice(since).find(({ text }) => !/^(\[Doctor\]|UniversalAdmin - \/admin )/.test(text))
    await until(first, { message: `${this.name} to be answered "${line}"` })
    await this.server.tick() // The rest of a longer answer would be taken for the next one.
    return first()
  }

  /** Waits for a message with `expected` in it - by default one that is new since the call; returns its text. */
  async sees (expected, { since = this.messages.length, position, timeout } = {}) {
    const found = await until(
      () => this.messages.slice(since).find(message => (!position || message.position === position) && appearsIn(expected, message.text)),
      { timeout, message: () => `${this.name} to see "${expected}". Since then:\n${this.transcript(since)}` })
    return found.text
  }

  /** Whether something with `expected` in it was shown since `since` (see now()). */
  saw (expected, since = 0, position) {
    return this.messages.slice(since).some(message => (!position || message.position === position) && appearsIn(expected, message.text))
  }

  /** Clicks the text with `expected` in it in the newest chat message that has one: runs its command, or tells the server. */
  async clickText (expected) {
    const click = await until(
      () => this.messages.findLast(message => clickIn(message.component, text => appearsIn(expected, text))),
      { message: () => `a clickable "${expected}" for ${this.name}. Last seen:\n${this.transcript(-10)}` })
      .then(message => clickIn(message.component, text => appearsIn(expected, text)))
    if (click.action === 'run_command') return this.say(click.command ?? click.value)
    if (click.action !== 'custom') throw new Error(`A click on "${expected}" does ${JSON.stringify(click)}`)
    this.answer(click)
  }

  /**
   * Switches staff mode on. After joining the plugin first looks for an inventory a crash left behind; if the
   * database takes its time, /staff answers "try again in a moment" - and so does this.
   */
  async enterStaffMode () {
    const entered = t('moderation.result.staffmode-enter')
    const checking = t('moderation.action.staffmode-recovering')
    const start = this.now()
    await until(async () => {
      const since = this.now()
      this.say('/staff')
      await until(() => this.saw(entered, since) || this.saw(checking, since), { message: 'an answer to /staff' })
      return this.saw(entered, since) || sleep(500)
    }, { message: () => `${this.name} to be in staff mode. Since then:\n${this.transcript(start)}` })
  }

  /** Waits like sees(), and returns the commands behind the buttons of that message. */
  async offered (expected, { since = this.messages.length, timeout } = {}) {
    await this.sees(expected, { since, timeout })
    return commandsIn(this.messages.slice(since).find(message => message.component && appearsIn(expected, message.text)).component)
  }

  /** Waits like sees(), and clicks the button of that message that runs no command, such as [Undo]. */
  async press (expected, { since = this.messages.length, timeout } = {}) {
    await this.sees(expected, { since, timeout })
    this.answer(this.messages.slice(since).filter(message => message.component && appearsIn(expected, message.text))
      .flatMap(message => clicksIn(message.component)).find(click => click.action === 'custom'))
  }

  /** Tells the server that a text only it knows the meaning of was clicked. */
  answer (click) {
    // Paper knows the click by a UUID: four numbers in the packet, which the client library hands out as hex digits.
    const uuid = click.payload.id.replaceAll('-', '').match(/.{8}/g).map(part => Number.parseInt(part, 16) | 0)
    sendClickAction(this.bot._client, click.id, { id: nbt.intArray(uuid) })
  }

  /** The current end of the messages, to look only at later ones with sees() and saw(). */
  now () { return this.messages.length }

  /** What the player saw since `since`, for error messages. */
  transcript (since) {
    const lines = this.messages.slice(since).map(({ position, text }) => `    ${position}: ${text}`)
    if (this.ended) lines.push(`    (disconnected: ${this.refused})`)
    return lines.slice(-30).join('\n') || '    nothing'
  }

  // --- Menus ---------------------------------------------------------------------

  /** Runs a command that opens a menu and waits for the page with that title. */
  async open (command, title) {
    this.say(command)
    return this.menu.shown(title)
  }

  /** Waits for a form (dialog), optionally one whose title contains `title`. */
  async asked (title) {
    const form = await until(() => this.form && (!title || appearsIn(title, this.form.title)) && this.form,
      { message: () => `${this.name} to be shown a form${title ? ` "${title}"` : ''}. ${this.form ?? this.menu}` })
    // Paper accepts the answer to a dialog from the tick after it was shown - no human is faster, a test is.
    await this.server.tick()
    return form
  }

  // --- The world -----------------------------------------------------------------

  /** Whether `name` is in this player's tab list. */
  lists (name) { return Object.hasOwn(this.bot.players, name) && this.bot.players[name].listed !== false }

  /** The player called `name` as an entity in this client's world, or undefined. */
  entity (name) { return Object.values(this.bot.entities).find(entity => entity.type === 'player' && entity.username === name) }

  /** Whether a floating text (text display) with `expected` in it is in this client's world. */
  displays (expected) {
    return Object.values(this.bot.entities).some(entity => entity.name === 'text_display' &&
      Object.values(entity.metadata ?? {}).some(value => value && typeof value === 'object' && appearsIn(expected, plainText(value))))
  }

  /** Walks for `duration` ms with a key held down. */
  async walk (duration = 1_000, key = 'forward') {
    this.bot.setControlState(key, true)
    await new Promise(resolve => setTimeout(resolve, duration))
    this.bot.setControlState(key, false)
  }

  /** Long enough to be told what has waited for them, with everything that counts as playing. */
  async playAWhile () {
    await sleep(3_500)
    await this.walk()
    this.say('good evening everybody')
    await sleep(1_500)
  }

  /** Throws one of the held item on the ground (Q), or all of them. */
  drop ({ all = false } = {}) { this.#hands(all ? 3 : 4) }

  /** Swaps what is in the two hands (F). */
  swapHands () { this.#hands(6) }

  /**
   * Clicks a slot of the own inventory screen (9-35 storage, 36-44 hotbar, 45 off hand) without any other window
   * open. `mode` is the protocol's: 0 click, 1 shift click, 4 throw away.
   */
  clickInventory (slot, { right = false, mode = 0 } = {}) { this.bot._client.write('window_click', windowClick(0, slot, right, mode)) }

  /** Dies, and waits for the respawn - or only for the death screen. */
  async die ({ respawn = true } = {}) {
    let [dead, back] = [false, false]
    this.bot.once('death', () => {
      dead = true
      this.bot.once('spawn', () => { back = true })
    })
    // Whoever has just come into a world cannot be hurt until their game has loaded it.
    await until(async () => {
      // A nick makes the server respawn them in place, and mineflayer takes them for dead from then on.
      this.bot.isAlive = true
      await this.server.query(`kill ${this.name}`)
      await until(() => dead, { timeout: 1_000 })
      return true
    }, { timeout: 20_000, message: `${this.name} to die` })
    if (respawn) await until(() => back, { message: `${this.name} to respawn` })
  }

  /** Right-clicks a sign, which opens its editor, and enters a line. */
  async writeOnSign ({ x, y, z }, text) {
    const block = await until(() => {
      const found = this.bot.blockAt(this.bot.entity.position.clone().set(x, y, z))
      return found?.name.endsWith('sign') && found
    }, { message: 'the sign' })
    const opened = new Promise(resolve => this.bot._client.once('open_sign_entity', resolve))
    await this.bot.activateBlock(block)
    await opened
    this.bot._client.write('update_sign', { location: { x, y, z }, isFrontText: true, text1: text, text2: '', text3: '', text4: '' })
    await this.server.tick()
  }

  /** Puts an anvil there and a stick into the hand, types a new name for it and takes the result; returns the inventory. */
  async renameInAnvil ({ x, y, z }, name) {
    const { server } = this
    await server.query(`setblock ${x} ${y} ${z} minecraft:anvil`)
    await server.query(`clear ${this.name}`)
    await server.query(`item replace entity ${this.name} hotbar.0 with minecraft:stick`)
    const block = await until(() => {
      const found = this.bot.blockAt(this.bot.entity.position.clone().set(x, y, z))
      return found?.name === 'anvil' && found
    }, { message: 'the anvil' })
    await this.bot.activateBlock(block)
    await until(() => this.menu.isOpen && this.menu.filled, { message: 'the anvil to open' })
    // 0 and 1 are the anvil's inputs, 2 its result, 30 the first slot of the hotbar.
    await this.menu.clickSlot(30, { shift: true })
    await server.tick()
    this.bot._client.write('name_item', { name })
    await server.tick()
    await this.menu.clickSlot(2, { shift: true })
    await server.tick()
    await this.menu.close()
    await server.tick()
    const inventory = await server.nbt(this.name, 'Inventory')
    if (!inventory.includes('minecraft:stick')) throw new Error(`The item of ${this.name} is gone: ${inventory}`)
    return inventory
  }

  /** Dropping and swapping share a packet with digging. */
  #hands (status) {
    this.bot._client.write('block_dig', { status, location: { x: 0, y: 0, z: 0 }, face: 0, sequence: 0 })
  }

  // --- Coming and going -------------------------------------------------------------

  /** Waits for the server to end the connection; returns the text on the disconnect screen. */
  async kicked () {
    await until(() => this.ended, { message: `${this.name} to be kicked` })
    await this.#reasonFromServer()
    return this.refused
  }

  /**
   * A server that closes the connection while the client is still sending something can break it off before the
   * client has read why. The game does that with its own /kick as well, most of all right after joining. Then
   * what the server says it sent has to do.
   */
  async #reasonFromServer () {
    if (!/ECONNABORTED|ECONNRESET|EPIPE/.test(this.refused)) return
    const line = new RegExp(`^${this.name}(?: \\(\\S+\\))? lost connection: ([\\s\\S]+)$`)
    const said = () => this.server.log.slice(this.logStart).map(({ text }) => line.exec(text)?.[1]).findLast(Boolean)
    try {
      this.refused = await until(said, { timeout: 2_000 })
    } catch {
      // It says nothing either: the broken connection stays the reason.
    }
  }

  /** Leaves like someone closing the game. */
  leave () { if (!this.ended) this.bot.end('leaving') }

  /** Leaves and waits until the server has noticed. */
  async quit () {
    this.leave()
    await until(() => this.ended, { message: `${this.name} to leave` })
    await until(async () => await this.server.nbt(this.name, 'Pos') === null,
      { message: `the server to notice that ${this.name} left` })
  }

  /** Leaves and comes back with the same settings; returns the new client. */
  async rejoin () {
    if (!this.ended) await this.quit()
    return this.server.join(this.name, { language: this.language })
  }
}

function commandsIn (component) {
  return clicksIn(component).filter(click => click.action === 'run_command').map(click => click.command ?? click.value)
}

/** What the buttons of a message do, from left to right. */
function clicksIn (component) {
  if (Array.isArray(component)) return component.flatMap(clicksIn)
  if (!component || typeof component !== 'object') return []
  const click = component.click_event ?? component.clickEvent
  return [...(click ? [click] : []), ...clicksIn(component.extra)]
}
