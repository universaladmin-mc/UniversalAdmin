// UniversalAdmin itself. Each picture starts with a closed menu and an empty chat, everybody in their place, and leaves
// the server as it found it.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, only, put } from '../content.mjs'

const shots = [
  {
    name: '01-main-menu',
    async take ({ menu, client, shot }) {
      await menu('/admin', 'UniversalAdmin')
      // The last item: its text hides no other one.
      await client.hover('Settings')
      await shot('Everything in one menu', 'Type /admin to get to players, moderation, reports, worlds, the server and the settings.', { featured: true })
    }
  },
  {
    name: '02-reports',
    async take ({ server, chat, menu, client, shot }) {
      await chat(() => server.as('Hazel99', 'Good morning! Is the market open again?'),
        () => server.as('Finley', 'Yes, since yesterday'),
        () => server.as('Juniper_B', '/report BlockBaron took the chests out of my farm'))
      await shot('Reports arrive instantly', 'A report shows up in the chat of the team, with buttons to open it or to go there.', { part: 'alert' })
      await menu('/admin reports', 'Reports')
      await client.click('BlockBaron')
      await client.screen('Report #')
      await client.hover('BlockBaron')
      await shot('One page per report', 'Take a report, look at both players and solve it without leaving the page.', { part: 'page' })
    }
  },
  {
    name: '03-punishment-form',
    async take ({ menu, client, shot }) {
      await menu('/admin moderate BlockBaron', 'BlockBaron')
      await client.click(['Temp Ban', 'Ban'])
      await client.choose('Reason', 'Griefing')
      await client.choose('Duration', '7d')
      await client.type('Took the chests out of a farm')
      await client.away()
      await shot('Punish with one form', 'Reason, duration and evidence on a single form - or everything in one command.')
    }
  },
  {
    name: '04-player-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Inventory backups')
      await shot('Players at a glance', 'Status, playtime, punishments, notes and every action for a player on one page.')
    }
  },
  {
    name: '05-inventory-backups',
    async take ({ menu, client, shot }) {
      await menu('/admin backups Juniper_B', 'Juniper_B')
      await client.hover('Death')
      await shot('Automatic inventory backups', 'Saved on death, when changing the world and whenever the team wants it.', { part: 'list' })
      await client.click('Death')
      await client.screen('#')
      await client.hover('Restore everything')
      await shot('Give lost items back', 'Look into a backup and restore all of it, or only the items that are missing.', { part: 'one' })
    }
  },
  {
    name: '06-schedule',
    async take ({ menu, client, shot }) {
      await menu('/admin schedule', 'Schedule')
      await client.hover('Nightly restart')
      await shot('The schedule', 'Restarts, announcements and clean-ups at fixed times, planned in the game.')
    }
  },
  {
    name: '07-ranks',
    async take ({ path, client, shot }) {
      await path(['Ranks', 'rank'])
      await client.hover('Finley')
      await shot('Ranks for the team', 'Give helpers and moderators their permissions without another plugin.')
    }
  },
  {
    name: '08-staff-mode',
    async take ({ server, client, shot }) {
      // Nobody behind the one in the middle, whose name is to be read below.
      await only(server, 'Willow_K', 'Hazel99')
      await put(server, 'TomTom42', [-350.5, 943.2, -70, 0])
      await put(server, VIEWER, [-346.5, 943.5, 94.3, 6])
      await server.query(`gamemode creative ${VIEWER}`)
      await server.as(VIEWER, '/staff')
      await client.hud(true)
      await client.ask({ do: 'slot', slot: 0 })
      // The name of the item in the hand, and the tool that shows whom one looks at.
      await sleep(3_500)
      await client.ask({ do: 'clear-chat' })
      await shot('Staff mode', 'Invisible, with the tools of the team in the hotbar and your own items kept safe.')
      await server.as(VIEWER, '/staff')
      await server.query(`gamemode spectator ${VIEWER}`)
    }
  },
  {
    name: '09-chat-protection',
    async take ({ server, path, chat, client, shot }) {
      await path('Chat', 'Chat protection')
      await client.hover('Last violations', 'Violations')
      await shot('Chat protection', 'Rules against spam, capital letters, advertising and unwanted words.', { part: 'rules' })
      await only(server, 'TomTom42', 'Juniper_B')
      await chat(() => server.as(VIEWER, '/admin filter test JOIN play.example.com NOW, YOU LOSER!!!!!!!!!!'))
      await shot('Try the rules out', 'One command shows what a message would trigger and what players would see.', { part: 'test' })
    }
  },
  {
    name: '10-audit-log',
    async take ({ path, client, shot }) {
      await path(['Audit Log', 'Audit'])
      await client.hover('Ban')
      await shot('Know who did what', 'Every action of the team is logged and can be searched in the game.')
    }
  },
  {
    name: '11-invsee',
    async take ({ menu, client, shot }) {
      await menu('/invsee TomTom42', 'TomTom42')
      await client.hover('Layout')
      await shot('Inventories, live', 'See and change the inventory, armour and ender chest of a player.')
    }
  },
  {
    name: '12-performance',
    async take ({ path, client, shot }) {
      await path('Performance')
      await client.hover('World Performance', 'Worlds')
      await shot('Find lag fast', 'TPS, memory, worlds and entities in one place, with safe ways to clean up.')
    }
  },
  {
    name: '13-gamerules',
    async take ({ path, client, shot }) {
      await path('Worlds', 'world', ['Gamerules', 'Game rules'])
      await client.hover('keep_inventory')
      await shot('Gamerules per world', 'Every gamerule of a world, changed with a click.')
    }
  },
  {
    name: '14-history',
    async take ({ server, chat, client, shot }) {
      await only(server, 'TomTom42', 'Juniper_B')
      await chat(() => server.as(VIEWER, '/history TomTom42', '/checkban TomTom42'))
      await client.ask({ do: 'chat', text: '/checkban TomTom42' })
      await shot('The whole history', 'One command shows what a player has done before and whether something is active.')
    }
  },
  {
    name: '15-settings',
    async take ({ menu, client, shot }) {
      await menu('/admin settings', 'Settings')
      await client.click('moderation')
      await client.screen('moderation')
      await client.hover('Vanish after rejoining', 'rejoin')
      await shot('Settings in the game', 'Change everything without touching a file, each setting with its explanation.')
    }
  },
  {
    name: '16-server',
    async take ({ path, client, shot }) {
      await path('Server')
      await client.hover('Maintenance: ', 'Maintenance')
      await shot('Server at a glance', 'Maintenance, player limit, server list text and plugins on one page.')
    }
  },
  {
    // The last one: it changes the clock of the schedule, which can be read in the audit log.
    name: '06-schedule-countdown',
    async take ({ server, chat, shot }) {
      // The restart is at four in the morning, its first warning a quarter of an hour before. Now it is that time.
      const wait = 6
      const now = Math.floor(Date.now() / 1000) % 86_400
      let offset = (3 * 60 + 45) * 60 - wait - now
      if (offset < -43_200) offset += 86_400
      if (offset > 43_200) offset -= 86_400
      const time = new Date(Math.abs(offset) * 1000).toISOString().slice(11, 19)
      await server.as(VIEWER, `/admin settings set schedule.time-zone ${offset < 0 ? '-' : '+'}${time}`)
      await chat(() => sleep((wait + 3) * 1000))
      await shot('Announced restarts', 'Players are told in time, and the team can put a restart off with one click.')
      await server.as(VIEWER, '/admin schedule skip nightly-restart', '/admin settings reset schedule.time-zone')
    }
  }
]

export default {
  history: true,
  config: {
    'moderation.alts.enabled': true,
    // Everything happens within a minute here.
    'reports.cooldown': '0s',
    'reports.max-open-per-player': 0
  },
  shots
}
