// Simple Voice Chat for the other players: connected like somebody with the mod, and nothing but silence to say. What is
// in the packets is as in 2.6.x (compatibility version 20).

import { createCipheriv, createDecipheriv, randomBytes } from 'node:crypto'
import { createSocket } from 'node:dgram'
import { until } from '../lib/wait.mjs'
import { string, varint } from './extras.mjs'

const COMPATIBILITY = 20
const MICROPHONE = 1
const AUTHENTICATE = 5
const AUTHENTICATED = 6
const KEEP_ALIVE = 8
const CHECK = 9
const CHECKED = 10
/** An Opus frame of 20 ms with nothing in it. */
const SILENCE = Buffer.from([0xf8, 0xff, 0xfe])

export class Voice {
  /** @param extra a player who is on the server, see extras.mjs */
  constructor (extra) {
    this.extra = extra
    this.sequence = 0
    this.socket = createSocket('udp4')
    this.socket.on('message', message => this.#received(message))
    this.socket.on('error', () => {})
  }

  async connect () {
    const { extra } = this
    extra.onPayload = (channel, content) => {
      if (channel === 'voicechat:secret') {
        this.secret = Buffer.from(content.subarray(0, 16))
        this.port = content.readInt32BE(16)
        this.id = Buffer.from(content.subarray(20, 36))
      }
      if (channel === 'voicechat:joined_group') this.group = content[0] ? Buffer.from(content.subarray(1, 17)) : null
    }
    // The server only sends what a client has asked for.
    extra.payload('minecraft:register', Buffer.from(['secret', 'state', 'states', 'remove_state', 'add_group', 'remove_group', 'joined_group',
      'add_category', 'remove_category'].map(name => `voicechat:${name}`).join('\0')))
    const version = Buffer.alloc(4)
    version.writeInt32BE(COMPATIBILITY)
    extra.payload('voicechat:request_secret', version)
    await until(() => this.secret, { timeout: 10_000, message: `the voice chat to answer ${extra.name}` })
    this.timer = setInterval(() => this.#tick(), 200)
    await until(() => this.connected, { timeout: 15_000, message: `${extra.name} to be connected to the voice chat` })
    return this
  }

  /** Opens a group that everybody can join, or joins one. */
  async join (group) {
    if (typeof group === 'string') this.extra.payload('voicechat:create_group', string(group), Buffer.from([0, 0, 0]))
    else this.extra.payload('voicechat:set_group', group, Buffer.from([0]))
    await until(() => this.group, { timeout: 10_000, message: `${this.extra.name} to be in the group` })
    return this.group
  }

  /** Talks until it is told to be quiet. */
  talk (talking) {
    clearInterval(this.talking)
    if (!talking) return
    this.talking = setInterval(() => {
      const number = Buffer.alloc(8)
      number.writeBigInt64BE(BigInt(this.sequence++))
      this.#send(MICROPHONE, varint(SILENCE.length), SILENCE, number, Buffer.from([0]))
    }, 20)
  }

  close () {
    clearInterval(this.timer)
    clearInterval(this.talking)
    this.socket.close()
  }

  #tick () {
    if (!this.known) this.#send(AUTHENTICATE, this.id, this.secret)
    else if (!this.connected) this.#send(CHECK)
  }

  #received (message) {
    // One byte that is always the same, and how long the rest is.
    const at = message[1] & 128 ? 3 : 2
    const decipher = createDecipheriv('aes-128-gcm', this.secret, message.subarray(at, at + 12))
    decipher.setAuthTag(message.subarray(-16))
    const type = Buffer.concat([decipher.update(message.subarray(at + 12, -16)), decipher.final()])[0]
    if (type === AUTHENTICATED) this.known = true
    else if (type === CHECKED) this.connected = true
    else if (type === KEEP_ALIVE) this.#send(KEEP_ALIVE)
  }

  #send (type, ...content) {
    const start = randomBytes(12)
    const cipher = createCipheriv('aes-128-gcm', this.secret, start)
    const packet = Buffer.concat([start, cipher.update(Buffer.concat([Buffer.from([type]), ...content])), cipher.final(), cipher.getAuthTag()])
    this.socket.send(Buffer.concat([Buffer.from([255]), this.id, varint(packet.length), packet]), this.port, '127.0.0.1')
  }
}
