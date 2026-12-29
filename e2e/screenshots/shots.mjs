// The pictures of the gallery, in the order of docs/release/modrinth.md. Each one starts with a closed menu and an empty
// chat, everybody in their place, and leaves the server as it found it.

import { sleep } from '../lib/wait.mjs'
import { PLACES, VIEW, VIEWER, only, put } from './content.mjs'

export const SHOTS = [
  {
    name: '01-main-menu',
    async take ({ menu, client, shot }) {
      await menu('/admin', 'UniversalAdmin')
      // The last item: its text hides no other one.
      await client.hover('Settings')
      await shot()
    }
  },
  {
    name: '02-reports',
    async take ({ server, chat, menu, client, shot }) {
      await chat(() => server.as('Hazel99', 'Good morning! Is the market open again?'),
        () => server.as('Finley', 'Yes, since yesterday'),
        () => server.as('Juniper_B', '/report BlockBaron took the chests out of my farm'))
      await shot('-alert')
      await menu('/admin reports', 'Reports')
      await client.click('BlockBaron')
      await client.screen('Report #')
      await client.hover('BlockBaron')
      await shot('-page')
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
      await shot()
    }
  },
  {
    name: '04-player-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Inventory backups')
      await shot()
    }
  },
  {
    name: '05-inventory-backups',
    async take ({ menu, client, shot }) {
      await menu('/admin backups Juniper_B', 'Juniper_B')
      await client.hover('Death')
      await shot('-list')
      await client.click('Death')
      await client.screen('#')
      await client.hover('Restore everything')
      await shot('-one')
    }
  },
  {
    name: '06-schedule',
    async take ({ menu, client, shot }) {
      await menu('/admin schedule', 'Schedule')
      await client.hover('Nightly restart')
      await shot()
    }
  },
  {
    name: '07-ranks',
    async take ({ path, client, shot }) {
      await path(['Ranks', 'rank'])
      await client.hover('Finley')
      await shot()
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
      await shot()
      await server.as(VIEWER, '/staff')
      await server.query(`gamemode spectator ${VIEWER}`)
    }
  },
  {
    name: '09-chat-protection',
    async take ({ server, path, chat, client, shot }) {
      await path('Chat', 'Chat protection')
      await client.hover('Last violations', 'Violations')
      await shot('-rules')
      await only(server, 'TomTom42', 'Juniper_B')
      await chat(() => server.as(VIEWER, '/admin filter test JOIN play.example.com NOW, YOU LOSER!!!!!!!!!!'))
      await shot('-test')
    }
  },
  {
    name: '10-audit-log',
    async take ({ path, client, shot }) {
      await path(['Audit Log', 'Audit'])
      await client.hover('Ban')
      await shot()
    }
  },
  {
    name: '11-invsee',
    async take ({ menu, client, shot }) {
      await menu('/invsee TomTom42', 'TomTom42')
      await client.hover('Layout')
      await shot()
    }
  },
  {
    name: '12-performance',
    async take ({ path, client, shot }) {
      await path('Performance')
      await client.hover('World Performance', 'Worlds')
      await shot()
    }
  },
  {
    name: '13-gamerules',
    async take ({ path, client, shot }) {
      await path('Worlds', 'world', ['Gamerules', 'Game rules'])
      await client.hover('keep_inventory')
      await shot()
    }
  },
  {
    name: '14-history',
    async take ({ server, chat, client, shot }) {
      await only(server, 'TomTom42', 'Juniper_B')
      await chat(() => server.as(VIEWER, '/history TomTom42', '/checkban TomTom42'))
      await client.ask({ do: 'chat', text: '/checkban TomTom42' })
      await shot()
    }
  },
  {
    name: '15-settings',
    async take ({ menu, client, shot }) {
      await menu('/admin settings', 'Settings')
      await client.click('moderation')
      await client.screen('moderation')
      await client.hover('Vanish after rejoining', 'rejoin')
      await shot()
    }
  },
  {
    name: '16-server',
    async take ({ path, client, shot }) {
      await path('Server')
      await client.hover('Maintenance: ', 'Maintenance')
      await shot()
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
      await shot()
      await server.as(VIEWER, '/admin schedule skip nightly-restart', '/admin settings reset schedule.time-zone')
    }
  }
]

/** What a shot can use. */
function tools (server, client, folder, name) {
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
    shot: async (suffix = '') => client.shot(`${folder}/${name}${suffix}.png`)
  }
}

/** Takes the pictures whose name has one of `wanted` in it; without any, all of them. Returns those that failed. */
export async function take (server, client, folder, wanted, log = console.log) {
  const failed = []
  for (const { name, take } of SHOTS) {
    if (wanted.length && !wanted.some(part => name.includes(part))) continue
    try {
      await noTips()
      await client.close()
      for (const [player, place] of Object.entries({ ...PLACES, [VIEWER]: VIEW })) await put(server, player, place)
      await client.ask({ do: 'clear-chat' })
      await take(tools(server, client, folder, name))
      log(`  ${name}`)
    } catch (error) {
      failed.push(name)
      log(`  ${name}: ${error.message}`)
    }
  }
  return failed
}

/** Every twenty minutes the schedule says something in the chat: not in the middle of a picture. */
async function noTips () {
  const left = 20 * 60_000 - Date.now() % (20 * 60_000)
  if (left < 45_000) await sleep(left + 3_000)
}
