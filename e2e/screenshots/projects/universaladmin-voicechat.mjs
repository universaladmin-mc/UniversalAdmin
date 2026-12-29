// The extension for Simple Voice Chat. The viewer has the mod, the others are connected as if they had it. Nobody's
// microphone is used, see client/src/.../HiddenWindow.java.

import { sleep } from '../../lib/wait.mjs'
import { PLACES, VIEWER, only, put } from '../content.mjs'
import { Voice } from '../voice.mjs'

/** Who is connected; Hazel99 does not have the mod. */
const TALKING = Object.keys(PLACES).filter(name => name !== 'Hazel99')

const voice = (server, name) => server.players.get(name).voice

const shots = [
  {
    name: '01-voice-mute',
    async take ({ menu, client, shot }) {
      await menu('/admin moderate BlockBaron', 'BlockBaron')
      await client.click(await client.slot('Mute'))
      await client.choose('Reason', 'Spam')
      await client.choose('Mute in', 'Voice chat only')
      await client.type('Plays loud music')
      await client.away()
      await shot('Mute the voice', 'Every mute, temporary or permanent, covers the chat, the voice chat or both.', { featured: true })
    }
  },
  {
    name: '02-muted',
    async take ({ server, chat, client, shot }) {
      await only(server, 'TomTom42', 'Willow_K')
      await server.query(`voicemute ${VIEWER} 1h Plays loud music`)
      await sleep(1_000)
      await chat(() => client.ask({ do: 'talk' }))
      await shot('Muted players know why', 'Whoever talks although they are muted reads that nobody hears them, for how long and why.')
      await server.query(`unmute ${VIEWER}`)
    }
  },
  {
    name: '03-profile',
    async take ({ menu, client, shot }) {
      await menu('/admin player TomTom42', 'TomTom42')
      await client.hover('Voice Chat')
      await shot('Who is connected', 'The profile shows whether a player has the mod, is connected and in which group they talk.')
    }
  },
  {
    name: '04-staff-group',
    async take ({ server, chat, client, shot }) {
      const members = [VIEWER, 'Willow_K', 'Finley']
      await only(server, 'Willow_K', 'Hazel99')
      await put(server, 'Willow_K', [-351, 942.4, -85, 0])
      await put(server, 'Finley', [-351.4, 940, -60, 0])
      for (const name of members.slice(1)) await server.as(name, '/admin voicegroup')
      await chat(() => server.as(VIEWER, '/admin voicegroup'))
      voice(server, 'Willow_K').talk(true)
      await sleep(1_500)
      await shot('A group for staff', 'One command joins the hidden voice group of the team: only staff hear each other there.')
      voice(server, 'Willow_K').talk(false)
      for (const name of members) await server.as(name, '/admin voicegroup')
    }
  },
  {
    name: '05-settings',
    async take ({ menu, client, shot }) {
      await menu('/admin settings', 'Settings')
      await client.click('voicechat')
      await client.screen('voicechat')
      await client.hover('Silence vanished staff')
      await shot('Vanished means silent', 'Nobody hears staff who are vanished, so their voice does not give them away.')
    }
  }
]

export default {
  plugins: ['voicechat-bukkit', 'universaladmin-voicechat'],
  mods: ['voicechat-fabric'],
  // Dark behind the text above the hotbar, too.
  options: { backgroundForChatOnly: false },
  clientSettings: {
    'config/voicechat/voicechat-client.properties': Object.entries({
      config_version: 1, onboarding_finished: true, muted: false, microphone_activation_type: 'VOICE', voice_chat_volume: 0, java_microphone_implementation: false,
      use_natives: false
    }).map(([key, value]) => `${key}=${value}\n`).join('')
  },
  /** On the port of the server, and only for this computer. */
  before (server) {
    server.folderFor('plugins/voicechat')
    server.write('plugins/voicechat/voicechat-server.properties', 'port=-1\nbind_address=127.0.0.1\n')
  },
  async populate (server) {
    for (const name of ['Willow_K', 'Finley']) await server.query(`e2e permission ${name} universaladmin.voicechat.staffgroup true`)
    for (const name of TALKING) server.players.get(name).voice = await new Voice(server.players.get(name)).connect()
    const group = await voice(server, 'Juniper_B').join('Farm')
    await voice(server, 'TomTom42').join(group)
  },
  shots
}
