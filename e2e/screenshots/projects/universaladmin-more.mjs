// More of UniversalAdmin than its gallery shows, for guides and announcements.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, only, put } from '../content.mjs'
import gallery from './universaladmin.mjs'

const shots = [
  {
    name: '01-schedule',
    async take ({ menu, client, shot }) {
      await menu('/admin schedule', 'Schedule')
      await client.hover('Nightly restart')
      await shot('The schedule', 'Restarts, announcements and clean-ups at fixed times, planned in the game.')
    }
  },
  {
    name: '02-ranks',
    async take ({ path, client, shot }) {
      await path(['Staff & rights', 'Ranks', 'rank'])
      await client.hover('Moderator')
      await shot('Ranks for the team', 'Helper, moderator, admin: what each of them may do, and how to give somebody a rank.')
    }
  },
  {
    name: '03-staff-mode',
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
    name: '04-audit-log',
    async take ({ path, client, shot }) {
      await path(['Audit Log', 'Audit'])
      await client.hover('Ban')
      await shot('Know who did what', 'Every action of the team is logged and can be searched in the game.')
    }
  },
  {
    name: '05-invsee',
    async take ({ menu, client, shot }) {
      await menu('/invsee TomTom42', 'TomTom42')
      await client.hover('Layout')
      await shot('Inventories, live', 'See and change the inventory, armour and ender chest of a player.')
    }
  },
  {
    name: '06-performance',
    async take ({ path, client, shot }) {
      await path('Performance')
      await client.hover('World Performance', 'Worlds')
      await shot('Find lag fast', 'TPS, memory, worlds and entities in one place, with safe ways to clean up.')
    }
  },
  {
    name: '07-gamerules',
    async take ({ path, client, shot }) {
      await path('Worlds', 'world', ['Gamerules', 'Game rules'])
      await client.hover('Keep inventory')
      await shot('Gamerules per world', 'Every gamerule of a world, changed with a click.')
    }
  },
  {
    name: '08-history',
    async take ({ server, chat, client, shot }) {
      await only(server, 'TomTom42', 'Juniper_B')
      await chat(() => server.as(VIEWER, '/history TomTom42', '/checkban TomTom42'))
      await client.ask({ do: 'chat', text: '/checkban TomTom42' })
      await shot('The whole history', 'One command shows what a player has done before and whether something is active.')
    }
  },
  {
    name: '09-settings',
    async take ({ menu, client, shot }) {
      await menu('/admin settings', 'Settings')
      await client.click('Vanish & staff mode')
      await client.screen('Vanish')
      await client.hover('Still in vanish after coming back', 'rejoin')
      await shot('Settings in the game', 'Change everything without touching a file, each setting with its explanation.')
    }
  },
  {
    name: '10-server',
    async take ({ path, client, shot }) {
      await path('Server')
      await client.hover('Maintenance: ', 'Maintenance')
      await shot('Server at a glance', 'Maintenance, player limit, server list text and plugins on one page.')
    }
  },
  {
    // The last one: it changes the clock of the schedule, which can be read in the audit log.
    name: '11-schedule-countdown',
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

export default { ...gallery, shots }
