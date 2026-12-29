// The question a game asks for its server list, and what the server answers. No player joins for it.

import { createRequire } from 'node:module'
import { connect } from 'node:net'
import { plainText } from './component.mjs'

/** https://minecraft.wiki/w/Java_Edition_protocol/Data_types#VarInt_and_VarLong */
function varInt (number) {
  const bytes = []
  do {
    bytes.push((number & 0x7f) | (number > 0x7f ? 0x80 : 0))
    number >>>= 7
  } while (number)
  return Buffer.from(bytes)
}

/** The number at `at` and where the next thing begins, or null if not all of it is there yet. */
function readVarInt (data, at) {
  let value = 0
  for (let shift = 0; at < data.length; shift += 7) {
    const byte = data[at++]
    value |= (byte & 0x7f) << shift
    if (!(byte & 0x80)) return [value, at]
  }
  return null
}

const packet = (...parts) => {
  const content = Buffer.concat(parts)
  return Buffer.concat([varInt(content.length), content])
}

/** The answer as the server sends it, for a client of the protocol `protocol`. */
function status (port, protocol) {
  return new Promise((resolve, reject) => {
    const socket = connect(port, '127.0.0.1')
    let data = Buffer.alloc(0)
    socket.setTimeout(10_000, () => socket.destroy(new Error('the server did not answer the ping')))
    socket.on('error', reject)
    socket.on('close', () => reject(new Error('the server closed the connection without an answer')))
    socket.on('connect', () => {
      const host = Buffer.from('127.0.0.1')
      const handshake = [varInt(0), varInt(protocol), varInt(host.length), host, Buffer.from([port >> 8, port & 0xff]), varInt(1)]
      socket.write(Buffer.concat([packet(...handshake), packet(varInt(0))]))
    })
    socket.on('data', chunk => {
      data = Buffer.concat([data, chunk])
      const length = readVarInt(data, 0)
      if (!length || data.length < length[1] + length[0]) return
      const [, afterId] = readVarInt(data, length[1])
      const [size, start] = readVarInt(data, afterId)
      resolve(JSON.parse(data.toString('utf8', start, start + size)))
      socket.destroy()
    })
  })
}

/**
 * What a server list shows: `text` (both lines), `online` and `max` players, the `names` that appear when the mouse
 * is on that number, and `instead`, the text the game shows in its place when the server speaks another protocol.
 */
export async function ping (port) {
  const version = process.env.E2E_CLIENT_VERSION
  const protocol = createRequire(import.meta.url)('minecraft-data').versionsByMinecraftVersion.pc[version].version
  const answer = await status(port, protocol)
  return {
    text: plainText(answer.description),
    online: answer.players?.online,
    max: answer.players?.max,
    names: (answer.players?.sample ?? []).map(player => player.name).sort(),
    instead: answer.version.protocol === protocol ? null : answer.version.name
  }
}
