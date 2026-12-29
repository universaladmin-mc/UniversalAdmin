// The extension for WorldGuard: regions in the menu, and why somebody may not build where they are.

import { sleep } from '../../lib/wait.mjs'
import { lookDown, offlineId, put } from '../content.mjs'

/** They own a region, but are not here. */
const AWAY = ['IvyStone', 'MossyOak', 'PixelPia', 'Thistle']

/** The regions of the town: corners (x and z), priority, owners, members, flags, and what they inherit from. */
const REGIONS = {
  oakhaven: { from: [-460, 860], to: [-260, 1020], owners: ['Alex'], members: ['Willow_K', 'Finley'], flags: { pvp: 'deny', 'creeper-explosion': 'deny', 'fire-spread': 'deny' } },
  arena: { from: [-420, 880], to: [-390, 910], priority: 20, owners: ['Willow_K'], flags: { pvp: 'allow', 'item-drop': 'deny' }, parent: 'oakhaven' },
  bridge: { from: [-340, 960], to: [-325, 968], priority: 10, owners: ['Alex'], flags: { build: 'deny' }, parent: 'oakhaven' },
  'farm-juniper': { from: [-420, 960], to: [-390, 990], priority: 10, owners: ['Juniper_B'], members: ['Hazel99'], flags: { 'block-trampling': 'deny' }, parent: 'oakhaven' },
  'farm-mossy': { from: [-385, 975], to: [-370, 995], priority: 10, owners: ['MossyOak'], members: ['Thistle'], flags: { 'block-trampling': 'deny' }, parent: 'oakhaven' },
  harbour: { from: [-300, 900], to: [-270, 930], priority: 10, owners: ['Finley'], members: ['Hazel99', 'TomTom42'], parent: 'oakhaven' },
  'house-hazel': { from: [-388, 956], to: [-380, 966], priority: 10, owners: ['Hazel99'], parent: 'oakhaven' },
  'house-thistle': { from: [-384, 946], to: [-374, 954], priority: 10, owners: ['Thistle'], parent: 'oakhaven' },
  'house-tomtom': { from: [-394, 946], to: [-386, 955], priority: 10, owners: ['TomTom42'], members: ['Hazel99'], parent: 'oakhaven' },
  library: { from: [-400, 930], to: [-392, 938], priority: 10, owners: ['PixelPia'], flags: { 'item-frame-rotation': 'deny' }, parent: 'oakhaven' },
  lighthouse: { from: [-275, 880], to: [-265, 890], priority: 10, owners: ['Finley'], parent: 'oakhaven' },
  market: {
    from: [-372, 930],
    to: [-344, 958],
    priority: 10,
    owners: ['Juniper_B'],
    members: ['BlockBaron', 'IvyStone'],
    flags: { use: 'allow', 'chest-access': 'deny', 'enderman-grief': 'deny' },
    parent: 'oakhaven'
  },
  'mine-entrance': { from: [-440, 900], to: [-430, 910], priority: 10, owners: ['Alex'], flags: { 'mob-spawning': 'deny' }, parent: 'oakhaven' },
  orchard: { from: [-330, 970], to: [-310, 990], priority: 10, owners: ['IvyStone'], members: ['MossyOak'], parent: 'oakhaven' },
  'stall-baron': { from: [-356, 938], to: [-354, 941], priority: 20, owners: ['BlockBaron'], flags: { 'chest-access': 'allow' }, parent: 'market' },
  stables: { from: [-325, 930], to: [-312, 940], priority: 10, owners: ['Willow_K'], members: ['TomTom42'], flags: { ride: 'deny' }, parent: 'oakhaven' },
  'town-hall': { from: [-410, 940], to: [-398, 952], priority: 10, owners: ['Alex'], members: ['Willow_K'], flags: { 'block-break': 'deny' }, parent: 'oakhaven' }
}

/** The file WorldGuard keeps them in. YAML reads JSON as well. */
function regionFile () {
  const people = (names = []) => names.length ? { 'unique-ids': names.map(offlineId) } : {}
  const corner = ([x, z], y) => ({ x, y, z })
  return JSON.stringify({
    regions: {
      __global__: { type: 'global', priority: 0, flags: {}, owners: {}, members: {} },
      ...Object.fromEntries(Object.entries(REGIONS).map(([name, { from, to, priority = 0, owners, members, flags = {}, parent }]) => [name, {
        type: 'cuboid', min: corner(from, -64), max: corner(to, 319), priority, flags, owners: people(owners), members: people(members), ...(parent && { parent })
      }]))
    }
  }, null, 2)
}

const shots = [
  {
    name: '01-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Region:')
      await shot('Why can\'t I build?', 'The profile of a player tells which region they are in and what they may not do there.', { featured: true })
    }
  },
  {
    name: '02-reasons',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.click('Region:')
      await client.screen('TomTom42: regions')
      await client.hover('Open chests')
      await shot('The reason behind it', 'No chests for TomTom42, because the region market has chest-access on deny. One click opens the region.')
    }
  },
  {
    name: '03-regions',
    async take ({ menu, client, shot }) {
      await menu('/admin region', 'Regions')
      await client.click('world')
      await client.screen('Regions in world')
      await client.hover('market')
      await shot('All regions of a world', 'The regions of a world in one list, each with its size, priority, owners and what it inherits from.')
    }
  },
  {
    name: '04-region',
    async take ({ menu, client, shot }) {
      await menu('/admin region market', 'Region market')
      await client.hover('chest-access')
      await shot('One page per region', 'Size, priority, owners, members and flags of a region: click on what you want to change.')
    }
  },
  {
    name: '05-flag',
    async take ({ server, menu, client, shot }) {
      await lookDown(server)
      await menu('/admin region market', 'Region market')
      await client.click('chest-access')
      await client.form()
      await client.away()
      await shot('Change a flag', 'A form with what the flag does, its value and for whom it counts.')
    }
  },
  {
    name: '06-delete',
    async take ({ menu, client, shot }) {
      await menu('/admin region market', 'Region market')
      await client.click('Delete the region')
      await client.screen('Delete region')
      await client.hover(12)
      await shot('Asked before deleting', 'What goes with the region and how many others inherit from it, before anything happens.')
    }
  }
]

export default {
  plugins: ['worldedit-bukkit', 'worldguard-bukkit', 'universaladmin-worldguard'],
  async before (server) {
    server.folderFor('plugins/WorldGuard/worlds/world')
    server.write('plugins/WorldGuard/worlds/world/regions.yml', regionFile())
  },
  async populate (server) {
    // The names of owners are known from their last visit.
    for (const name of AWAY) {
      await server.join(name)
      await put(server, name, [-336.5, 946.5, 0, 0])
    }
    await sleep(500)
    for (const name of AWAY) {
      server.players.get(name).leave()
      server.players.delete(name)
    }
  },
  shots
}
