// LightBlockCrafting, without UniversalAdmin. Light is only to be seen at night: its pictures are the only ones that are
// not taken in the morning.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, only } from '../content.mjs'

/** Where light blocks are, and how bright: x, z, level. */
const VILLAGE = [[-351, 947, 15], [-355, 943, 15], [-357, 950, 15], [-362, 946, 15], [-352, 939, 15], [-364, 953, 15], [-367, 942, 15], [-371, 949, 15],
  [-363, 938, 15], [-372, 957, 15], [-378, 945, 15], [-349, 951, 15]]

/** From bright to dark, all of them just below the viewer's eyes. */
const ROW = [[-352, 948, 15], [-352, 946, 12], [-352, 944, 9], [-352, 942, 6], [-352, 940, 3]].map(light => [...light, 100])

async function evening (server, lights) {
  // The sun is gone, but its red is still there.
  await server.run('time set 13500')
  for (const [x, z, level, y] of lights) {
    const place = y ? `positioned ${x} ${y} ${z}` : `positioned ${x} 0 ${z} positioned over motion_blocking_no_leaves positioned ~ ~1 ~`
    await server.query(`execute ${place} run setblock ~ ~ ~ light[level=${level}]`)
  }
  // What the plugin offers for lights that were set by hand.
  await server.as(VIEWER, '/lightblock repair 48')
  await sleep(2_500)
}

async function morning (server) {
  await server.run('fill -380 90 930 -345 120 957 air replace light', 'kill @e[type=text_display]', 'kill @e[type=interaction]', 'time set 2000')
}

/** A crafting table with what light blocks are made of, as if the viewer had clicked on one. */
async function craftingTable (server, client) {
  await client.hud(false)
  await server.run(`gamemode survival ${VIEWER}`, `clear ${VIEWER}`)
  for (const [slot, item] of ['glass 32', 'glowstone_dust 48', 'glowstone 24'].entries()) await server.query(`item replace entity ${VIEWER} inventory.${slot} with ${item}`)
  await server.command(`stage workbench ${VIEWER}`, /\[E2EStage\] done/)
  await client.screen('Crafting')
}

/** The search above the recipes. */
const SEARCH = { x: 145, y: 71 }

/** A light block among the recipes, five in a row. */
const recipe = level => ({ x: 103 + (level - 1) % 5 * 25, y: 94 + Math.floor((level - 1) / 5) * 25 })

/** The button with the green book, which opens and closes the recipes. */
async function recipeBook (client) {
  const { x, y } = (await client.state()).widgets.find(({ kind }) => kind === 'ImageButton')
  await client.ask({ do: 'click', x, y })
  await sleep(500)
}

const shots = [
  {
    name: '01-levels',
    async take ({ server, chat, client, shot }) {
      await only(server)
      await evening(server, ROW)
      await server.run(`clear ${VIEWER}`, `gamemode survival ${VIEWER}`)
      for (const level of [3, 6, 9, 12, 15]) await server.as(VIEWER, `/lightblock give ${level} ${VIEWER} ${level + 1}`)
      await client.ask({ do: 'slot', slot: 4 })
      await chat(() => sleep(3_500))
      await shot('Fifteen levels of light', 'Whoever holds a light block sees how bright each one is, everybody else only sees the light.', { featured: true })
      await server.query(`clear ${VIEWER}`)
      await morning(server)
    }
  },
  {
    name: '02-invisible',
    async take ({ server, chat, shot }) {
      await only(server, 'TomTom42', 'Willow_K')
      await evening(server, VILLAGE)
      await chat(() => sleep(1_500))
      await shot('Light without a lamp', 'Invisible light blocks make a village bright at night, wherever a torch would be in the way.')
      await morning(server)
    }
  },
  {
    name: '03-crafting',
    async take ({ server, client, shot }) {
      await craftingTable(server, client)
      await recipeBook(client)
      await client.ask({ do: 'click', ...SEARCH })
      await client.ask({ do: 'write', text: 'light block' })
      await sleep(800)
      await client.ask({ do: 'point', ...recipe(15) })
      await shot('A recipe for each level', 'All fifteen recipes are in the recipe book from the start, no command and no creative mode needed.')
      await recipeBook(client)
    }
  },
  {
    name: '04-glass-and-glowstone',
    async take ({ server, client, shot }) {
      await craftingTable(server, client)
      await recipeBook(client)
      await client.ask({ do: 'click', ...SEARCH })
      await client.ask({ do: 'write', text: 'light block' })
      await sleep(800)
      // The game puts everything where it belongs.
      await client.ask({ do: 'point', ...recipe(8) })
      await sleep(300)
      await client.ask({ do: 'click', ...recipe(8) })
      await sleep(800)
      await recipeBook(client)
      await client.hover(0)
      await shot('Glass and glowstone', 'One glass and some glowstone make a light block: the more glowstone, the brighter the light.')
    }
  }
]

export default {
  core: false,
  plugins: ['LightBlockCrafting'],
  // The brightest of the ordinary settings: more to be seen in the evening.
  options: { gamma: 1.0 },
  async before (server) {
    server.folderFor('plugins/LightBlockCrafting')
    server.write('plugins/LightBlockCrafting/config.yml', 'telemetry:\n  enabled: false\n')
  },
  shots
}
