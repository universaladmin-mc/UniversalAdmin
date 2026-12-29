// The extension for Vault: money and groups on the profile, with EssentialsX as the economy plugin.

import { VIEWER, lookDown } from '../content.mjs'

const BALANCES = { Alex: 8200, Willow_K: 5120, Finley: 2310.5, TomTom42: 840, Juniper_B: 14760, BlockBaron: 31925, Hazel99: 415.75 }

/** What a permission plugin would know, the main group first. */
const GROUPS = {
  players: {
    Alex: ['owner'],
    Willow_K: ['moderator', 'builder'],
    Finley: ['helper'],
    TomTom42: ['builder', 'event-team'],
    Juniper_B: ['trader'],
    BlockBaron: ['trader'],
    Hazel99: ['member']
  },
  prefixes: { owner: '&4[Owner]', moderator: '&9[Mod]', helper: '&b[Helper]', builder: '&2[Builder]', 'event-team': '&d[Event]', trader: '&6[Trader]', member: '&7[Member]' }
}

/** EssentialsX has commands with these names, too, and its own would be used instead. */
const GAME_COMMANDS = ['tp', 'gamemode', 'clear', 'give', 'time', 'weather', 'kill', 'kick', 'ban', 'mute', 'freeze', 'vanish', 'history']

const shots = [
  {
    name: '01-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Money & group')
      await shot('Money and group', 'Balance, group and prefix of a player on their profile, from whatever plugin works with Vault.', { featured: true })
    }
  },
  {
    name: '02-history',
    async take ({ menu, client, shot }) {
      await menu('/admin money TomTom42', 'Money: TomTom42')
      await client.hover('by Willow_K')
      await shot('Who gave them that?', 'The money page has the last changes by staff: who, how much, why, and the balance before and after.')
    }
  },
  {
    name: '03-give',
    async take ({ server, menu, client, shot }) {
      await lookDown(server)
      await menu('/admin money TomTom42', 'Money: TomTom42')
      await client.click('Give money')
      await client.form()
      await client.type('250', 'Won the build contest')
      await client.away()
      await shot('Give, take or set', 'A form with the amount and the reason. Each kind of change has a permission of its own.')
    }
  },
  {
    name: '04-confirm',
    async take ({ server, menu, client, shot }) {
      await menu('/admin money TomTom42', 'Money: TomTom42')
      await client.click('Give money')
      await client.form()
      await client.type('25000', 'Won the build contest')
      await client.press('Confirm')
      await client.screen('Change that much money?')
      await client.hover(13)
      await shot('Large amounts ask first', 'One zero too many? Above an amount you choose, staff see the new balance and have to confirm it.')
    }
  },
  {
    name: '05-audit-log',
    async take ({ path, client, shot }) {
      await path(['Audit Log', 'Audit'])
      await client.hover('Money given')
      await shot('Everything is written down', 'Every change of a balance is in the audit log, with the reason.')
    }
  }
]

export default {
  plugins: ['Vault', 'EssentialsX', 'universaladmin-vault'],
  groups: true,
  async before (server) {
    server.folderFor('plugins/Essentials')
    server.write('plugins/Essentials/config.yml', `locale: en
update-check: false
ops-name-color: none
currency-symbol: "$"
custom-join-message: none
# The stage is set with the game's own commands.
disabled-commands: [${GAME_COMMANDS.join(', ')}]
`)
    server.folderFor('plugins/E2EGroups')
    server.write('plugins/E2EGroups/config.yml', JSON.stringify(GROUPS, null, 2))
  },
  async populate (server) {
    for (const kind of ['give', 'take', 'set']) await server.query(`e2e permission Willow_K universaladmin.vault.${kind} true`)
  },
  async arrived (server) {
    for (const [name, balance] of Object.entries(BALANCES)) await server.query(`eco set ${name} ${balance}`)
    await server.as(VIEWER, '/admin money TomTom42 give 150 Helped with the bridge')
    await server.as('Willow_K', '/admin money TomTom42 take 90 Paid twice by the shop')
    await server.as('Willow_K', '/admin money TomTom42 give 350 Found the lost cat of Hazel99')
  },
  shots
}
