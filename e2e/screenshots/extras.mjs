// The other players: just enough of the protocol to be on the server and stand where they are put. The real client
// shows them, commands are typed for them by the server's stage plugin. The packet numbers come from the client's own
// jar (client/src/.../PacketIds.java); what is in the few packets used here is as in 26.3.

import { connect } from 'node:net'
import { until } from '../lib/wait.mjs'

/** The sides of a block, as the protocol counts them. */
export const [UP, NORTH, SOUTH, WEST, EAST] = [1, 2, 3, 4, 5]

export class Extra {
  /** @param packets what PacketIds printed */
  constructor (packets, port, name) {
    Object.assign(this, { packets, name, phase: 'login', received: Buffer.alloc(0) })
    this.socket = connect({ host: '127.0.0.1', port, noDelay: true })
    this.socket.on('data', data => this.#data(data))
    this.socket.on('error', error => { this.ended ??= error.message })
    this.socket.on('close', () => { this.ended ??= 'disconnected' })
    this.socket.on('connect', () => {
      // The one packet of the handshake: what is coming is a login.
      this.#write(0, varint(packets.protocol), string('127.0.0.1'), Buffer.from([port >> 8, port & 255]), varint(2))
      this.#send('hello', string(name), Buffer.alloc(16))
    })
  }

  async connected () {
    await until(() => this.ended || (this.phase === 'play' && this.placed), { timeout: 30_000, message: `${this.name} to join` })
    if (this.ended) throw new Error(`${this.name} could not join: ${this.ended}`)
    return this
  }

  leave () {
    this.voice?.close()
    this.socket.destroy()
  }

  /** Breaks a block at once: in creative mode, and not with a sword in the hand. */
  dig (block) { this.#send('player_action', varint(0), position(block), Buffer.from([UP]), varint(0)) }

  /** Clicks on one side of a block: puts what is in the hand there, or opens it. */
  use (block, side = UP) {
    const cursor = Buffer.alloc(12)
    // The middle of that side.
    const at = [0.5, 0.5, 0.5]
    at[[1, 2, 0][side >> 1]] = side & 1
    at.forEach((value, index) => cursor.writeFloatBE(value, index * 4))
    this.#send('use_item_on', varint(0), position(block), varint(side), cursor, Buffer.from([0, 0]), varint(0))
  }

  /** Moves the stack in a slot of the open container to the other side, like a click with shift. */
  move (slot) {
    if (!this.window) throw new Error(`${this.name} has nothing open`)
    const number = Buffer.alloc(2)
    number.writeInt16BE(slot)
    // What the game believes has changed: nothing, the server knows better and says so.
    this.#send('container_click', varint(this.window), varint(0), number, Buffer.from([0]), varint(1), varint(0), Buffer.from([0]))
  }

  close () {
    if (this.window) this.#send('container_close', varint(this.window))
    this.window = null
  }

  /** A message for a plugin. What plugins send goes to `onPayload(channel, content)`. */
  payload (channel, ...content) { this.#send('custom_payload', string(channel), ...content) }

  #data (data) {
    this.received = Buffer.concat([this.received, data])
    for (;;) {
      const length = readVarint(this.received, 0)
      if (!length || this.received.length < length.next + length.value) return
      const packet = this.received.subarray(length.next, length.next + length.value)
      this.received = this.received.subarray(length.next + length.value)
      const id = readVarint(packet, 0)
      this.#handle(id.value, packet.subarray(id.next))
    }
  }

  #handle (id, content) {
    const is = name => this.packets[this.phase][`in ${name}`] === id
    if (this.phase === 'login') {
      if (is('login_compression')) throw new Error('The server must not compress: network-compression-threshold=-1')
      if (is('login_disconnect')) this.ended = content.toString('utf8')
      if (is('login_finished')) {
        this.#send('login_acknowledged')
        this.phase = 'configuration'
        // Language, view distance, chat, colours, every layer of the skin, right hand, no filter, in the list, particles.
        this.#send('client_information', string('en_us'), Buffer.from([2, 0, 1, 127, 1, 0, 1, 0]))
      }
      return
    }
    if (is('keep_alive')) this.#send('keep_alive', content)
    else if (is('ping')) this.#send('pong', content)
    else if (is('disconnect')) this.ended = 'kicked'
    else if (is('custom_payload')) {
      const channel = readVarint(content, 0)
      const end = channel.next + channel.value
      this.onPayload?.(content.toString('utf8', channel.next, end), content.subarray(end))
    }
    else if (this.phase === 'configuration') {
      if (is('select_known_packs')) this.#send('select_known_packs', varint(0))
      else if (is('finish_configuration')) {
        this.#send('finish_configuration')
        this.phase = 'play'
      }
    } else if (is('player_position')) {
      const answer = this.#moved(content)
      // A tick later, like the game: the server judges how far somebody moved by the tick.
      setTimeout(() => {
        this.#send('accept_teleportation', answer)
        // After joining, dying and changing the world: until then nothing can happen to a player.
        if (!this.loaded) this.#send('player_loaded')
        this.placed = this.loaded = true
      }, 50)
    } else if (is('open_screen')) {
      this.window = readVarint(content, 0).value
    } else if (is('respawn')) {
      this.loaded = false
    } else if (is('chunk_batch_finished')) {
      const perTick = Buffer.alloc(4)
      perTick.writeFloatBE(20)
      this.#send('chunk_batch_received', perTick)
    } else if (is('player_combat_kill')) {
      // Back again.
      this.#send('client_command', varint(0))
    } else if (is('start_configuration')) {
      this.#send('configuration_acknowledged')
      this.phase = 'configuration'
    }
  }

  /** Where a teleport leads: the server wants to hear that in the answer, since 26.3 with the place. */
  #moved (content) {
    const teleport = readVarint(content, 0)
    const at = teleport.next
    // Place, speed, direction, and which of them are relative to what was before.
    const relative = content.readInt32BE(at + 56)
    const now = [0, 8, 16].map(offset => content.readDoubleBE(at + offset)).concat(content.readFloatBE(at + 48), content.readFloatBE(at + 52))
    this.place = now.map((value, index) => relative & (1 << index) ? value + (this.place?.[index] ?? 0) : value)
    const answer = Buffer.alloc(32)
    this.place.forEach((value, index) => index < 3 ? answer.writeDoubleBE(value, index * 8) : answer.writeFloatBE(value, 24 + (index - 3) * 4))
    return Buffer.concat([content.subarray(0, at), answer])
  }

  #send (name, ...content) {
    const id = this.packets[this.phase][`out ${name}`]
    if (id === undefined) throw new Error(`This version has no packet ${name} (${this.phase})`)
    this.#write(id, ...content)
  }

  #write (id, ...content) {
    const packet = Buffer.concat([varint(id), ...content])
    if (!this.socket.destroyed) this.socket.write(Buffer.concat([varint(packet.length), packet]))
  }
}

/** A block, in one number. */
function position ([x, y, z]) {
  const bytes = Buffer.alloc(8)
  bytes.writeBigUInt64BE((BigInt(x & 0x3FFFFFF) << 38n) | (BigInt(z & 0x3FFFFFF) << 12n) | BigInt(y & 0xFFF))
  return bytes
}

export function varint (value) {
  const bytes = []
  do {
    bytes.push((value & 127) | (value > 127 ? 128 : 0))
    value >>>= 7
  } while (value)
  return Buffer.from(bytes)
}

export function string (text) {
  const bytes = Buffer.from(text, 'utf8')
  return Buffer.concat([varint(bytes.length), bytes])
}

/** @returns {{value: number, next: number} | null} null if it is not all there yet */
function readVarint (buffer, at) {
  let value = 0
  for (let shift = 0; shift < 35; shift += 7) {
    if (at >= buffer.length) return null
    const byte = buffer[at++]
    value |= (byte & 127) << shift
    if (!(byte & 128)) return { value: value >>> 0, next: at }
  }
  throw new Error('This is no VarInt')
}
