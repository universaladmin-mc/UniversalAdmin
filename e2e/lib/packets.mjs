// Everything a server sends to a client, to look for what this client should never have been told: a chat line that
// does not show a name can still carry it in a hover text, and what the game draws nothing from is still readable.

/** A text inside a text, such as the data of a skin: a plain search does not find what is in there. */
const BASE64 = /[A-Za-z0-9+/]{40,}={0,2}/g

/** The landscape: megabytes without a name in them. */
const IGNORED = new Set(['map_chunk', 'update_light'])

export class Packets {
  /** @param client the connection of a mineflayer bot, before it has received anything */
  constructor (client) {
    this.seen = []
    client.on('raw', (buffer, { name }) => {
      if (!IGNORED.has(name)) this.seen.push({ name, content: Buffer.from(buffer) })
    })
  }

  /** The current end of the packets, to look only at later ones with holding(). */
  now () { return this.seen.length }

  /** Every packet with `word` in it - upper and lower case do not matter - as its name and what is around the word. */
  holding (word, since = 0) {
    const wanted = word.toLowerCase()
    return this.seen.slice(since).flatMap(({ name, content }) => {
      const text = readable(content)
      const at = text.toLowerCase().indexOf(wanted)
      return at < 0 ? [] : [`${name}: ${text.slice(Math.max(0, at - 60), at + word.length + 60).replace(/[^\x20-\x7e]+/g, '~')}`]
    })
  }
}

function readable (content) {
  const text = content.toString('latin1')
  return [text, ...(text.match(BASE64) ?? []).map(part => Buffer.from(part, 'base64').toString('latin1'))].join('\n')
}
