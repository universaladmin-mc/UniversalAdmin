// Takes the pictures of a project (projects/*.mjs) and writes the list that goes with them.

import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { sleep } from '../lib/wait.mjs'
import { PLACES, VIEW, VIEWER, equip, put } from './content.mjs'

/** The list next to the pictures: file, title, description and whether it is the featured one. */
export const LIST = 'gallery.json'

/** What a shot can use. `keep` gets a picture and its texts. */
function tools (server, client, name, keep) {
  /** The viewer types a command that opens a menu. */
  const menu = async (command, title) => {
    await client.hud(false)
    await server.as(VIEWER, command)
    return client.screen(title)
  }
  return {
    server,
    client,
    menu,
    /** From the main menu from one menu to the next; each is called like the item that leads to it. */
    path: async (...items) => {
      await menu('/admin', 'UniversalAdmin')
      for (const item of items) {
        await client.click(item)
        await client.screen(item)
      }
    },
    /** What is said and answered, with nothing else in the chat. */
    chat: async (...steps) => {
      await client.close()
      await client.hud(true)
      await client.ask({ do: 'clear-chat' })
      for (const step of steps) await step()
      await sleep(600)
    },
    /**
     * The list of players, as long as Tab is held down. The game puts spectators at the end, in grey: for this the viewer
     * is a player like the others.
     */
    list: async () => {
      await equip(server)
      await server.query(`gamemode creative ${VIEWER}`)
      // Without it there is no list either.
      await client.hud(true)
      await client.ask({ do: 'slot', slot: 5 })
      // Until everybody is where they belong, and the name of the item in the hand is gone.
      await sleep(3_000)
      await client.ask({ do: 'players', shown: true })
      await sleep(500)
    },
    /**
     * Takes the picture. Title and description are the ones for the gallery, in English.
     * @param {{part?: string, featured?: boolean}} options `part` if there are several of one shot
     */
    shot: (title, description, { part, featured = false } = {}) =>
      keep({ file: `${name}${part ? `-${part}` : ''}.png`, title, description, featured })
  }
}

/**
 * Takes the pictures whose name has one of `wanted` in it; without any, all of them. Those of an earlier run stay in the
 * list. Returns the names of the shots that failed.
 */
export async function take (shots, server, client, folder, wanted, log = console.log) {
  const list = join(folder, LIST)
  const known = existsSync(list) ? JSON.parse(readFileSync(list, 'utf8')) : []
  const pictures = new Map(known.filter(({ file }) => existsSync(join(folder, file))).map(picture => [picture.file, picture]))
  const failed = []
  for (const { name, take } of shots) {
    if (wanted.length && !wanted.some(part => name.includes(part))) continue
    try {
      await noTips()
      if (!(await client.state()).ready) await client.join()
      await client.close()
      await client.ask({ do: 'players', shown: false })
      await server.run(`clear ${VIEWER}`, `gamemode spectator ${VIEWER}`)
      for (const [player, place] of Object.entries({ ...PLACES, [VIEWER]: VIEW })) await put(server, player, place)
      await client.ask({ do: 'clear-chat' })
      await take(tools(server, client, name, async picture => {
        await client.shot(join(folder, picture.file))
        pictures.set(picture.file, picture)
      }))
      log(`  ${name}`)
    } catch (error) {
      failed.push(name)
      log(`  ${name}: ${error.message}`)
    }
  }
  writeFileSync(list, JSON.stringify([...pictures.values()].sort((a, b) => a.file.replace('.png', '') < b.file.replace('.png', '') ? -1 : 1), null, 2) + '\n')
  return failed
}

/** Every twenty minutes the schedule says something in the chat: not in the middle of a picture. */
async function noTips () {
  const left = 20 * 60_000 - Date.now() % (20 * 60_000)
  if (left < 45_000) await sleep(left + 3_000)
}
