// withfriends: a server for friends, without UniversalAdmin.

import { sleep, until } from '../../lib/wait.mjs'
import { HOURS, VIEW, VIEWER, equip, offlineId, only, put } from '../content.mjs'

const DEATHS = { Alex: 14, Willow_K: 9, Finley: 22, TomTom42: 31, Juniper_B: 6, BlockBaron: 17, Hazel99: 3 }

/** Friends who are not here right now. */
const AWAY = ['IvyStone', 'MossyOak']

/** What the viewer still needs, by advancement; everything else of it is done. */
const MISSING = {
  'adventure/adventuring_time': ['deep_dark', 'eroded_badlands', 'ice_spikes', 'mushroom_fields', 'pale_garden', 'warm_ocean'].map(biome => `minecraft:${biome}`),
  'nether/explore_nether': ['minecraft:warped_forest'],
  'husbandry/complete_catalogue': ['minecraft:jellie', 'minecraft:siamese'],
  'husbandry/balanced_diet': ['chorus_fruit', 'enchanted_golden_apple', 'poisonous_potato', 'pufferfish', 'rabbit_stew'],
  'husbandry/bred_all_animals': ['minecraft:sniffer', 'minecraft:armadillo', 'minecraft:camel'],
  'husbandry/leash_all_frog_variants': [],
  'husbandry/whole_pack': ['ashen', 'rusty', 'striped'].map(wolf => `minecraft:${wolf}`),
  'adventure/kill_all_mobs': ['breeze', 'elder_guardian', 'evoker', 'parched', 'ravager', 'shulker', 'wither', 'zoglin'].map(mob => `minecraft:${mob}`),
  'adventure/trim_with_all_exclusive_armor_patterns': ['silence', 'spire', 'ward'].map(trim => `armor_trimmed_minecraft:${trim}_armor_trim_smithing_template_smithing_trim`)
}
/** Who has been where of that. */
const VISITED = {
  Juniper_B: ['ice_spikes'],
  Willow_K: ['pale_garden', 'ice_spikes'],
  TomTom42: ['ice_spikes', 'warm_ocean'],
  IvyStone: ['deep_dark', 'ice_spikes'],
  MossyOak: ['mushroom_fields']
}

const NETHER = 'minecraft:the_nether 8 90 8'
const END = 'minecraft:the_end 100 60 100'

/** To another dimension, on a floor of its own. */
async function travel (server, name, there) {
  const [dimension, x, y, z] = there.split(' ')
  await server.run(`execute in ${dimension} run forceload add ${x} ${z}`)
  await sleep(1_000)
  await server.run(`execute in ${dimension} run fill ${x - 1} ${y - 1} ${z - 1} ${+x + 1} ${+y + 2} ${+z + 1} air`,
    `execute in ${dimension} run fill ${x - 1} ${y - 1} ${z - 1} ${+x + 1} ${y - 1} ${+z + 1} obsidian`,
    `execute in ${dimension} run tp ${name} ${x} ${y} ${z}`)
}

/** Grass and earth behind the grey text of a dialog, not the sky, and nobody. */
async function lookDown (server) {
  await only(server)
  await server.query(`execute as ${VIEWER} at @s run tp @s ~ ~2 ~ 105 38`)
}

const shots = [
  {
    name: '01-missing',
    async take ({ server, menu, client, shot }) {
      await lookDown(server)
      await menu('/missing', 'What is still missing?')
      // The last one on the screen: its description hides no other button.
      await client.over('The Whole Pack')
      await shot('What is still missing', '/missing shows how far you are with every biome, every food and every animal, the closest first.')
    }
  },
  {
    name: '02-ask-a-friend',
    async take ({ server, menu, client, shot }) {
      await lookDown(server)
      await menu('/missing', 'What is still missing?')
      await client.press('Adventuring Time')
      await client.screen('Adventuring Time')
      await client.away()
      await shot('Ask a friend', 'The list of missing biomes tells you which friend has already been there, also while they are offline.')
    }
  },
  {
    name: '03-tab-list',
    async take ({ server, chat, client, list, shot }) {
      await only(server)
      await travel(server, 'BlockBaron', NETHER)
      await travel(server, 'Finley', END)
      await server.as('Hazel99', '/afk')
      await chat()
      // The plugin brings the list up to date every five seconds.
      await sleep(5_000)
      await list()
      await shot('Who is where', 'The tab list shows the world of every friend, who is AFK and how often everybody died.')
      await client.ask({ do: 'players', shown: false })
      await server.as('Hazel99', '/afk')
    }
  },
  {
    name: '04-chat',
    async take ({ server, chat, shot }) {
      await only(server, 'TomTom42', 'Juniper_B')
      await travel(server, 'BlockBaron', NETHER)
      await chat(() => server.as('Juniper_B', `@${VIEWER} the new bridge is done!`, '/coords'),
        () => server.as('BlockBaron', 'I found a fortress'),
        () => server.query('kill BlockBaron'),
        () => sleep(1_500),
        () => put(server, 'BlockBaron', [-336.5, 946.5, 0, 0]),
        () => server.as('Hazel99', '/afk dinner'),
        () => server.as('TomTom42', `/msg ${VIEWER} shall we surprise her with a boat?`))
      await shot('A chat for friends', 'Mentions, coordinates to copy, private messages and where somebody died, with the world in front.')
      await server.as('Hazel99', '/afk')
    }
  },
  {
    name: '05-hearts',
    async take ({ server, chat, shot }) {
      await only(server, 'Hazel99')
      await put(server, 'TomTom42', [-350.4, 941.6, -70, 0])
      await put(server, 'Juniper_B', [-351, 943.9, -90, 0])
      await server.run('damage TomTom42 7', 'damage Juniper_B 1', 'damage Hazel99 3')
      await chat(() => sleep(1_500))
      await shot('Hearts above the head', 'Everybody sees how much health a friend has left, so you know who needs help.', { featured: true })
      for (const name of ['TomTom42', 'Juniper_B', 'Hazel99']) await server.query(`effect give ${name} instant_health 1 4 true`)
    }
  },
  {
    name: '06-death-chest',
    async take ({ server, chat, client, shot }) {
      await only(server, 'Hazel99', 'Willow_K')
      await server.query('fill -356 90 936 -346 110 948 air replace chest')
      await equip(server)
      for (let slot = 0; slot < 24; slot++) await server.query(`item replace entity ${VIEWER} inventory.${slot} with ${slot % 2 ? 'cobblestone' : 'raw_iron'} ${slot + 9}`)
      await put(server, VIEWER, [-350.5, 941.5, 97, 0])
      await server.query(`gamemode survival ${VIEWER}`)
      await sleep(1_500)
      await chat(() => server.query(`kill ${VIEWER}`))
      // The button can only be pressed after a second.
      await sleep(1_500)
      await client.press('Respawn')
      await until(async () => !(await client.state()).screen, { message: 'the viewer to be back' })
      await server.query(`gamemode spectator ${VIEWER}`)
      await put(server, VIEWER, VIEW)
      await sleep(1_500)
      await shot('Nothing is lost', 'Whoever dies finds everything in a chest at that place and reads the coordinates in the chat.')
    }
  }
]

export default {
  core: false,
  plugins: ['withfriends'],
  async before (server) {
    server.folderFor('plugins/withfriends')
    // Nobody here moves on their own. What is not in the file gets its default from the plugin.
    server.write('plugins/withfriends/config.yml', 'afk:\n  timeout-seconds: 86400\ntelemetry:\n  enabled: false\n')
    server.write('plugins/withfriends/players.json', JSON.stringify(Object.fromEntries(Object.entries(HOURS).map(([name, hours]) =>
      [offlineId(name), { name, deaths: DEATHS[name], playtimeSeconds: hours * 3600 + 1320, lastJoin: '2026-12-01T18:00:00Z', lastSeen: '2026-12-01T21:00:00Z' }]))))
    server.write('bukkit.yml', server.read('bukkit.yml').replace('allow-end: false', 'allow-end: true'))
  },
  async populate (server) {
    await server.query('gamerule natural_health_regeneration false')
    // The viewer was here before; the client comes later, so nothing of this is on its screen.
    for (const name of [VIEWER, ...AWAY]) await server.join(name)
    for (const [advancement, parts] of Object.entries(MISSING)) {
      await server.query(`advancement grant ${VIEWER} only minecraft:${advancement}`)
      for (const part of parts) await server.query(`advancement revoke ${VIEWER} only minecraft:${advancement} ${part}`)
    }
    for (const [name, biomes] of Object.entries(VISITED)) {
      for (const biome of biomes) await server.query(`advancement grant ${name} only minecraft:adventure/adventuring_time minecraft:${biome}`)
    }
    await sleep(500)
    for (const name of [VIEWER, ...AWAY]) {
      server.players.get(name).leave()
      server.players.delete(name)
    }
    await sleep(1_500)
  },
  shots
}
