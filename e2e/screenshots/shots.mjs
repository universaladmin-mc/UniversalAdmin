// The pictures of the gallery, in the order of docs/release/modrinth.md. Each one starts with a closed menu and an empty
// chat, and leaves the server as it found it.

import { sleep } from '../lib/wait.mjs'
import { VIEWER } from './content.mjs'

export const SHOTS = [
  {
    name: '01-main-menu',
    async take ({ open, client, shot }) {
      await open('/admin', 'UniversalAdmin')
      await client.away()
      await shot()
    }
  },
  {
    name: '04-report-alert',
    async take ({ server, shot }) {
      await server.as('Hazel99', 'Good morning! Is the market open again?')
      await server.as('Finley', 'Yes, since yesterday')
      await server.as('Juniper_B', '/report BlockBaron took the chests out of my farm house')
      await sleep(600)
      await shot()
    }
  },
  {
    name: '06-player-profile',
    async take ({ open, client, shot }) {
      await open('/admin player TomTom42', 'TomTom42')
      await client.hover('Playtime')
      await shot()
    }
  }
]

/** What a shot can use. */
export function tools (server, client, folder) {
  return {
    server,
    client,
    /** The viewer types a command that opens a menu. */
    async open (command, title, item) {
      await client.hud(false)
      await server.as(VIEWER, command)
      return client.screen(title, item)
    },
    shot: async (suffix = '') => client.shot(`${folder}/${tools.current}${suffix}.png`)
  }
}

/** Takes the pictures whose name has one of `only` in it; without any, all of them. */
export async function take (server, client, folder, only, log = console.log) {
  const kit = tools(server, client, folder)
  const failed = []
  for (const { name, take } of SHOTS) {
    if (only.length && !only.some(part => name.includes(part))) continue
    tools.current = name
    await client.close()
    await sleep(300)
    await client.hud(true)
    await client.ask({ do: 'clear-chat' })
    try {
      await take(kit)
      log(`  ${name}`)
    } catch (error) {
      failed.push(name)
      log(`  ${name}: ${error.message}`)
    }
  }
  return failed
}
