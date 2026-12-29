// The extension for TAB: the tab list and the name tags follow nicks, vanish and staff mode.

import { sleep } from '../../lib/wait.mjs'
import { PLACES, VIEWER, only, put } from '../content.mjs'

/** Everybody's rank in TAB; whoever is not in here is a player like any other. */
const GROUPS = { [VIEWER]: 'owner', Willow_K: 'moderator', Finley: 'helper', BlockBaron: 'builder' }

/** Only to be seen in the list. */
const CROWD = ['AshTheMiner', 'Bramble_7', 'CobaltFox', 'IvyStone', 'MossyOak', 'PixelPia', 'Thistle']

/**
 * The list of players, as long as Tab is held down. The extension brings it up to date twice a second. The game puts
 * spectators at the end, in grey: for this the viewer is a player like the others.
 */
async function list (server, client) {
  await server.query(`gamemode creative ${VIEWER}`)
  await client.ask({ do: 'slot', slot: 5 })
  // Also until the name of the item in the hand is gone.
  await sleep(3_000)
  await client.ask({ do: 'players', shown: true })
  await sleep(500)
}

/** Willow_K watches without being seen, Finley is in staff mode. */
const onDuty = server => server.as('Willow_K', '/vanish').then(() => server.as('Finley', '/staff'))
const offDuty = onDuty

const shots = [
  {
    name: '01-tab-list',
    async take ({ server, chat, client, shot }) {
      await only(server)
      await onDuty(server)
      await chat()
      await list(server, client)
      await shot('Who is on duty', 'Staff see in the tab list who is vanished and who is in staff mode, right behind the name.', { featured: true })
      await offDuty(server)
    }
  },
  {
    name: '02-players-view',
    async take ({ server, chat, client, shot }) {
      await only(server)
      const mayDo = async allowed => {
        await server.run(`${allowed ? 'op' : 'deop'} ${VIEWER}`, `e2e permission ${VIEWER} uarank.owner ${allowed}`, `e2e permission ${VIEWER} tab.group.owner ${allowed}`)
        await sleep(1_500)
      }
      await mayDo(false)
      await onDuty(server)
      await chat()
      await list(server, client)
      await shot('What players see', 'The same moment for everybody else: vanished staff are not in the list at all.')
      await offDuty(server)
      await mayDo(true)
    }
  },
  {
    name: '03-name-tags',
    async take ({ server, chat, shot }) {
      await only(server, 'Hazel99')
      await put(server, 'Willow_K', [-351, 943.4, -85, 0])
      await put(server, 'Finley', [-350.6, 939.9, -50, 0])
      // From above, so that the ground is behind the names and not the sky.
      await server.query(`execute as ${VIEWER} at @s run tp @s ~ ~2.2 ~ 105 24`)
      await onDuty(server)
      await chat(() => sleep(1_500))
      await shot('Marks above the head', 'The same marks on the name tags, so staff notice at once who only they can see.')
      await offDuty(server)
    }
  },
  {
    name: '04-nicks',
    async take ({ server, chat, client, shot }) {
      await only(server)
      await server.as('Willow_K', '/nick Wren_H own')
      await chat(() => server.as(VIEWER, '/nick list'))
      await list(server, client)
      await shot('Nicks stay secret', 'A moderator with a nick is an ordinary player in the list: no rank, no colour, not at the top.')
      await client.ask({ do: 'players', shown: false })
      await server.as('Willow_K', '/unnick')
    }
  },
  {
    name: '05-settings',
    async take ({ menu, client, shot }) {
      await menu('/admin settings', 'Settings')
      await client.click('tab')
      await client.screen('tab')
      await client.hover('Vanish marker')
      await shot('Your own marks', 'Marks and the group for nicks are set in the game, with an explanation for each setting.')
    }
  }
]

export default {
  plugins: ['TAB', 'universaladmin-tab'],
  /** TAB has written its files: as an owner would fill them in. */
  async setup (server) {
    server.edit('plugins/TAB/config.yml', [
      ['header-footer.designs', { default: { header: ['', '&#E8A33D&lOakhaven', '&7Survival, market, arena', ''], footer: ['', '&7Online: &f%online%', ''] } }],
      ['scoreboard-teams.sorting-types', ['GROUPS:owner,moderator,helper,builder,default', 'PLACEHOLDER_A_TO_Z:%player%']],
      ['assign-groups-by-permissions', true],
      ['primary-group-finding-list', ['owner', 'moderator', 'helper', 'builder', 'default']],
      ['proxy-support.enabled', false],
      ['playerlist-objective.enabled', false]
    ])
    const rank = (name, colour) => ({ tabprefix: `${colour}${name} &f`, tagprefix: `${colour}${name} &f` })
    server.write('plugins/TAB/groups.yml', JSON.stringify({
      owner: rank('Owner', '&6'),
      moderator: rank('Mod', '&b'),
      helper: rank('Helper', '&a'),
      builder: rank('Builder', '&d'),
      _DEFAULT_: { tabprefix: '&7', tagprefix: '&7', customtabname: '%player%', tabsuffix: '', tagsuffix: '' }
    }, null, 2))
    for (const name of [VIEWER, ...Object.keys(PLACES), ...CROWD]) await server.query(`e2e permission ${name} tab.group.${GROUPS[name] ?? 'default'} true`)
    // For the picture on which the viewer is a player like the others.
    await server.query(`e2e permission ${VIEWER} tab.group.default true`)
    for (const [name, node] of [['Willow_K', 'universaladmin.moderation.vanish'], ['Willow_K', 'universaladmin.nick.use'],
      ['Finley', 'universaladmin.moderation.staffmode'], ['Finley', 'universaladmin.moderation.vanish']]) {
      await server.query(`e2e permission ${name} ${node} true`)
    }
    await server.command('tab reload', /reload/i)
  },
  async populate (server) {
    for (const name of CROWD) {
      await server.join(name)
      await put(server, name, [-336.5, 946.5, 0, 0])
    }
  },
  async arrived (server) {
    for (const [slot, item] of ['iron_sword', 'iron_pickaxe', 'iron_axe', 'bow', 'lantern 12', 'torch 48', 'bread 23', 'oak_planks 64', 'map'].entries()) {
      await server.query(`item replace entity ${VIEWER} hotbar.${slot} with ${item}`)
    }
  },
  shots
}
