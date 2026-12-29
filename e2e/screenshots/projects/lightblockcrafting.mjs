// LightBlockCrafting, without UniversalAdmin. Light is only to be seen in the dark: its pictures are the only ones that are
// taken at midnight.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, only } from '../content.mjs'

/** A plain away from the village, levelled and without a pattern, so that nothing but the light changes along the row. */
const PLAIN = { from: [-680, 1325], to: [-560, 1398], y: 110 }

/** From dark to bright, as far apart as the light needs to get from one to the next. */
const ROW = { 3: -627, 6: -624, 9: -621, 12: -618, 15: -615 }

/** Around the paths and in front of the houses: x and z. */
const OUTSIDE = [[-351, 948], [-350, 955], [-352, 962], [-359, 952], [-360, 961], [-366, 943], [-368, 947], [-370, 957], [-373, 964], [-375, 946], [-381, 956],
  [-386, 955], [-388, 947], [-393, 957]]

/** Inside the houses: x, y and z. */
const INSIDE = [[-379, 99, 950], [-384, 100, 961], [-390, 99, 951]]

/** The village from above, with the lake behind it. */
const ABOVE_THE_VILLAGE = '-349.5 107 943.5 72 24'

async function row (server) {
  const { from: [x0, z0], to: [x1, z1], y } = PLAIN
  const box = (low, high) => `${x0} ${low} ${z0} ${x1} ${high} ${z1}`
  await server.query(`forceload add ${x0} ${z0} ${x1} ${z1}`)
  await sleep(8_000)
  await server.run('gamerule max_block_modifications 1000000', `fill ${box(y, y + 26)} air`, `fill ${box(y - 5, y - 2)} dirt`, `fill ${box(y - 1, y - 1)} terracotta`, 'kill @e[type=item]')
  for (const [level, x] of Object.entries(ROW)) await server.query(`setblock ${x} ${y} 1370 light[level=${level}]`)
}

/** The village at midnight without a single lamp. */
async function darkVillage (server, client) {
  await only(server)
  await server.run('time set 18000', `clear ${VIEWER}`, `gamemode spectator ${VIEWER}`, `tp ${VIEWER} ${ABOVE_THE_VILLAGE}`, 'gamerule max_block_modifications 1000000')
  await client.hud(false)
  await sleep(1_000)
  for (const lamp of ['torch', 'wall_torch', 'lantern', 'light']) await server.query(`fill -460 80 890 -340 135 1010 air replace ${lamp}`)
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
    async take ({ server, client, shot }) {
      await row(server)
      // On a block that is not to be seen, a little above the lights.
      await server.run('time set 18000', `gamemode creative ${VIEWER}`, `tp ${VIEWER} -621.5 112 1375.4 190 24`, 'setblock -622 111 1375 barrier', `gamemode survival ${VIEWER}`)
      await server.as(VIEWER, `/lightblock give 15 ${VIEWER} 1`)
      // What the plugin offers for lights that were set by hand.
      await server.as(VIEWER, '/lightblock repair 48')
      await client.ask({ do: 'slot', slot: 0 })
      // The light block stays in the hand, which is not in the picture.
      await client.hud(false)
      await sleep(12_000)
      await shot('Fifteen levels of light', 'From a faint glimmer to as bright as day. Whoever holds a light block sees where the others are and their level.')
      await server.run('forceload remove all', 'time set 2000')
    }
  },
  {
    name: '02-invisible',
    async take ({ server, client, shot }) {
      await darkVillage(server, client)
      for (const [x, z] of OUTSIDE) await server.query(`execute positioned ${x} 0 ${z} positioned over motion_blocking_no_leaves run setblock ~ ~1 ~ light[level=15] keep`)
      for (const place of INSIDE) await server.query(`setblock ${place.join(' ')} light[level=15] keep`)
      await sleep(6_000)
      await shot('Light without a lamp', 'A village at midnight, lit by invisible light blocks alone: no torch, no lantern, nothing in the way.', { featured: true })
      await server.query('time set 2000')
    }
  },
  {
    name: '02b-before',
    async take ({ server, client, shot }) {
      await darkVillage(server, client)
      await sleep(6_000)
      await shot('The same place before', 'The same village at the same time without a single light block.')
      await server.query('time set 2000')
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
  async before (server) {
    server.folderFor('plugins/LightBlockCrafting')
    server.write('plugins/LightBlockCrafting/config.yml', 'telemetry:\n  enabled: false\n')
  },
  shots
}
