// The extension for MiniMOTD: what players see in their server list during maintenance.

/** Not to be counted, and not to be named. */
const VANISHED = ['Willow_K', 'Finley']

/** What the owner has set in MiniMOTD itself. */
const MOTD = `motd-enabled=true
icon-enabled=false
motds=[
  {
    icon=random
    line1="<gradient:#E8A33D:#FFE9A8><bold>Oakhaven</bold></gradient> <gray>- <white>survival with friends"
    line2="<gray>Market day on Saturday, <green>new arena</green> open"
  }
]
player-count-settings {
  servers=[]
  max-players=60
  max-players-enabled=true
}
`

const shots = [
  {
    name: '02-players',
    async take ({ client, shot }) {
      await client.servers('Oakhaven')
      await client.ask({ do: 'point', x: 369, y: 42 })
      await shot('Vanished stays vanished', 'Vanished staff are neither counted nor named in the server list, and MiniMOTD keeps its own text.')
    }
  },
  {
    name: '01-maintenance',
    async take ({ server, client, shot }) {
      await server.run('admin maintenance on Moving the market', 'admin minimotd end 2h30m')
      await client.servers('Oakhaven')
      await shot('Back in about two hours', 'During maintenance the server list says so, and until when - with a text of your own.', { featured: true })
    }
  }
]

export default {
  plugins: ['minimotd-paper', 'universaladmin-minimotd'],
  async before (server) {
    server.folderFor('plugins/MiniMOTD')
    server.write('plugins/MiniMOTD/main.conf', MOTD)
  },
  async populate (server) {
    for (const name of VANISHED) {
      await server.query(`e2e permission ${name} universaladmin.moderation.vanish true`)
      await server.as(name, '/vanish')
    }
  },
  shots
}
