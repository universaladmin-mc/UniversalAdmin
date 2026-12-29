// UniversalAdmin itself. Each picture starts with a closed menu and an empty chat, everybody in their place, and leaves
// the server as it found it.

import { sleep } from '../../lib/wait.mjs'
import { VIEWER, lookDown, only, put } from '../content.mjs'

const shots = [
  {
    name: '01-main-menu',
    async take ({ menu, client, shot }) {
      await menu('/admin', 'UniversalAdmin')
      await client.hover('Inventory backups')
      await shot('Everything in one menu', 'Type /admin: players, reports, inventory backups, the server and the settings are one click away.', { featured: true })
    }
  },
  {
    name: '02-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Bring to Me')
      await shot('Players at a glance', 'History, notes, inventory, punishments and help for one player, all on one page.')
    }
  },
  {
    name: '03-punishment-form',
    async take ({ server, menu, client, shot }) {
      await lookDown(server)
      await menu('/admin moderate BlockBaron', 'BlockBaron')
      await client.click('Ban')
      await client.choose('Reason', 'Griefing')
      await client.choose('Duration', '7 days')
      await client.away()
      await shot('Punish with one form', 'Reason and duration together: choose from the list or write your own.')
    }
  },
  {
    name: '04-punishments',
    async take ({ path, client, shot }) {
      await path('Moderation', 'All punishments')
      // The last one in its row: the text hides none of the others.
      await client.hover(17)
      await shot('Find every punishment', 'Bans, mutes, kicks and warnings in one list, each with its number, reason and who gave it. Filter and search are below.')
    }
  },
  {
    name: '05-report',
    async take ({ server, path, client, shot }) {
      await server.as('Juniper_B', '/report BlockBaron took the chests out of my farm')
      await path('Reports')
      await client.click('BlockBaron')
      await client.screen('Report #')
      await client.hover('Resolve')
      await shot('One page per report', 'Both players, the way to them, punishing and closing the report - all on one page.')
    }
  },
  {
    name: '06-vanished',
    async take ({ server, client, list, shot }) {
      await only(server, 'Willow_K', 'Hazel99')
      await put(server, 'Willow_K', [-350.5, 943.2, -70, 0])
      await server.as('Willow_K', '/staff')
      await list()
      await shot('Staff see each other', 'Willow is in staff mode: the team still sees her, in the world and in the list.', { part: '1-staff' })
      await client.ask({ do: 'players', shown: false })
      // Now with the eyes of somebody who may not see her.
      await server.query(`deop ${VIEWER}`)
      for (const right of ['uarank.owner', 'universaladmin.bypass.vanish']) await server.query(`e2e permission ${VIEWER} ${right} false`)
      try {
        await list()
        await shot('Players see nobody', 'The same moment for a player: nobody there, neither in the world nor in the list.', { part: '2-player' })
      } finally {
        await client.ask({ do: 'players', shown: false })
        await server.query(`e2e permission ${VIEWER} uarank.owner true`)
        await server.query(`e2e permission ${VIEWER} universaladmin.bypass.vanish true`)
        await server.query(`op ${VIEWER}`)
        await server.as('Willow_K', '/staff')
      }
    }
  },
  {
    name: '07-inventory-backup',
    async take ({ menu, client, shot }) {
      await menu('/admin backups Juniper_B', 'Juniper_B')
      await client.click('Death')
      await client.screen('#')
      // What is known about it.
      await client.hover('Death')
      await shot('Give lost items back', 'What somebody carried when they died, with the time, the place and the cause - and the buttons that restore it.')
    }
  },
  {
    name: '08-doctor',
    async take ({ server, path, client, shot }) {
      // A typing mistake, as it happens to everybody. The other finding is real: this server asks nobody for an account.
      server.configure({ 'reports.cooldown': '60 secnds' })
      await server.run('admin reload')
      try {
        await path('Server', 'Doctor')
        await client.hover(10)
        await shot('A doctor for the server', 'Says what is wrong with your server and what to do about it, the worst first.')
      } finally {
        server.configure({ 'reports.cooldown': '0s' })
        await server.run('admin reload')
      }
    }
  },
  {
    name: '09-chat-protection',
    async take ({ path, client, shot }) {
      await path('Chat', 'Chat protection')
      // A little to the left, for a gap between the text and the edge of the screen.
      await client.ask({ do: 'point', slot: await client.slot('Capital letters'), aside: -7 })
      await shot('Chat protection', 'Rules against advertising, spam, capital letters and blocked words. Each can be switched, and says how it reacts.')
    }
  },
  {
    name: '10-ban-screen',
    async take ({ server, client, shot }) {
      await server.run(`admin ban ${VIEWER} 3d Took the chests out of a farm`)
      try {
        await client.screen(['Disconnected', 'Connection Lost'])
        await shot('A ban with a number', 'The ban screen says why and until when, with the number of the ban and a line of your own.')
      } finally {
        await server.run(`admin unban ${VIEWER}`)
      }
    }
  },
  {
    name: '11-maintenance',
    async take ({ server, client, shot }) {
      await server.run('admin maintenance on New arena')
      try {
        await client.servers('Oakhaven')
        await shot('Maintenance, seen from outside', 'The server list tells players about it before they try to join, with a text of your own.')
      } finally {
        await server.run('admin maintenance off')
      }
    }
  },
  {
    name: '12-frozen',
    async take ({ server, client, shot }) {
      await only(server, 'BlockBaron', 'Hazel99')
      await put(server, 'BlockBaron', [-350.5, 943.2, -70, 0])
      await server.as('Willow_K', '/freeze BlockBaron Where are the chests?')
      await sleep(3_000)
      await client.ask({ do: 'clear-chat' })
      await client.hud(true)
      await shot('Frozen, and who did it', 'Staff see above a frozen player who froze them, and for how long.')
      await server.as('Willow_K', '/unfreeze BlockBaron')
    }
  }
]

export default {
  history: true,
  config: {
    'moderation.alts.enabled': true,
    // Everything happens within a minute here.
    'reports.cooldown': '0s',
    'reports.max-open-per-player': 0,
    'moderation.ban-screen.extra-line': '<gray>Appeal: <white>oakhaven.example/appeal',
    'maintenance.kick-message': '<gold><bold>We are building the new arena</bold></gold><newline><gray>Open again tonight - <white>see you there!'
  },
  shots
}
