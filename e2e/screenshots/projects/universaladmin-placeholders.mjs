// The extension for PlaceholderAPI: what UniversalAdmin knows, in the displays of other plugins. TAB draws them here.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, only, put } from '../content.mjs'

const BOARD = {
  title: '&#E8A33D&lOakhaven team',
  'display-condition': 'permission:universaladmin.reports.view',
  lines: [
    '',
    '&7Online||&f%universaladmin_online%',
    '&7Staff online||&b%universaladmin_staff_online%',
    '&7Vanished||&b%universaladmin_vanished_count%',
    '&7Open reports||&e%universaladmin_open_reports%',
    '&7Maintenance||&f%universaladmin_maintenance%',
    ''
  ]
}

/** Switches the board off or on again: it belongs to one picture only. */
const board = server => server.as(VIEWER, '/sb')

const shots = [
  {
    name: '01-team-board',
    async take ({ server, chat, shot }) {
      await only(server, 'TomTom42', 'Hazel99')
      await put(server, 'TomTom42', [-350.5, 943.2, -70, 0])
      await server.as('Willow_K', '/vanish')
      await chat(() => sleep(4_000))
      await shot('A board for the team', 'Open reports, vanished staff and maintenance on the scoreboard of a plugin like TAB.', { featured: true })
      await server.as('Willow_K', '/vanish')
    }
  },
  {
    name: '02-tab-list',
    async take ({ server, chat, list, shot }) {
      await only(server)
      await board(server)
      await server.as('Willow_K', '/mute Hazel99 1h Spam')
      await chat(() => sleep(1_500))
      await list()
      await shot('Ranks and mutes in the list', 'The staff rank in front of a name, and how long a mute still lasts behind it.')
      await server.as('Willow_K', '/unmute Hazel99')
      await board(server)
    }
  },
  {
    name: '03-try-one',
    async take ({ server, chat, client, shot }) {
      await only(server, 'TomTom42', 'Juniper_B')
      await board(server)
      await sleep(1_500)
      await chat(() => server.as(VIEWER, '/papi parse TomTom42 Warnings in force: %universaladmin_warnings%, punishments ever: %universaladmin_punishments%',
        '/papi parse Finley Rank: %universaladmin_rank%'))
      await client.ask({ do: 'chat', text: '/papi parse Finley Rank: %universaladmin_rank%' })
      await shot('Try them in the chat', 'With /papi parse you see what a placeholder says about a player before you use it.')
      await board(server)
    }
  }
]

export default {
  history: true,
  plugins: ['PlaceholderAPI', 'TAB', 'universaladmin-placeholderapi'],
  /** TAB has written its files: as an owner would fill them in. */
  async setup (server) {
    server.edit('plugins/TAB/config.yml', [
      ['header-footer.designs', { default: { header: ['', '&#E8A33D&lOakhaven', ''], footer: ['', '&7Online: &f%universaladmin_online%&7, staff: &b%universaladmin_staff_online%', ''] } }],
      ['scoreboard-teams.enabled', false],
      ['proxy-support.enabled', false],
      ['playerlist-objective.enabled', false],
      ['scoreboard.enabled', true],
      ['scoreboard.scoreboards', { team: BOARD }],
      ['conditions', {
        rank: { conditions: ['%universaladmin_rank%!='], type: 'AND', yes: '&b%universaladmin_rank% &f', no: '&7' },
        muted: { conditions: ['%universaladmin_muted%=yes'], type: 'AND', yes: ' &cmuted, %universaladmin_mute_remaining%', no: '' }
      }]
    ])
    server.write('plugins/TAB/groups.yml', JSON.stringify({ _DEFAULT_: { tabprefix: '%condition:rank%', customtabname: '%player%', tabsuffix: '%condition:muted%' } }, null, 2))
    await server.command('tab reload', /reload/i)
  },
  async populate (server) {
    await server.as('Juniper_B', '/report BlockBaron took the chests out of my farm')
    await server.as('Hazel99', '/report TomTom42 is standing in my shop door')
  },
  shots
}
