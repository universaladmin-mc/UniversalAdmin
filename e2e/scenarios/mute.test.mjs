import { assert, suite, t, until } from '../lib/harness.mjs'

const SIGN = { x: 21, y: -60, z: 20 }
const NOTICE = t('moderation.enforcement.muted-permanent', 'insults')

// Mutes are checked against memory. What keeps that up to date must work without the audit log, too.
for (const audit of [true, false]) {
  suite(audit ? 'mute' : 'mute-without-audit-log', { config: { 'audit.enabled': audit } }, ({ server, scenario }) => {
    scenario('muting somebody who is online counts at once, and so does lifting it', async () => {
      const mod = await server.join('OnlineMod', { op: true })
      const guest = await server.join('OnlineGuest')
      await standAtSign(guest)
      await everythingWorks(mod, guest, 'before')
      await mod.run('/mute OnlineGuest insults', t('moderation.result.mute', 'OnlineGuest', 'insults'))
      await everythingIsRefused(mod, guest, 'while muted')
      await mod.run('/unmute OnlineGuest', t('moderation.result.unmute', 'OnlineGuest', 1))
      await everythingWorks(mod, guest, 'afterwards')
    })

    scenario('who logs in muted is so from the first moment, and free at once after the unmute', async () => {
      const mod = await server.join('LoginMod', { op: true })
      let guest = await server.join('LoginGuest')
      await standAtSign(guest)
      await guest.quit()
      await mod.run('/mute LoginGuest insults', t('moderation.result.mute', 'LoginGuest', 'insults'))
      guest = await server.join('LoginGuest')
      await everythingIsRefused(mod, guest, 'right after joining')
      await mod.run('/unmute LoginGuest', t('moderation.result.unmute', 'LoginGuest', 1))
      await everythingWorks(mod, guest, 'afterwards')

      // Lifted while away: nothing is left of it.
      await mod.run('/mute LoginGuest insults', t('moderation.result.mute', 'LoginGuest', 'insults'))
      await guest.quit()
      await mod.run('/unmute LoginGuest', t('moderation.result.unmute', 'LoginGuest', 1))
      guest = await server.join('LoginGuest')
      await everythingWorks(mod, guest, 'after coming back')
    })

    async function standAtSign (player) {
      await server.query(`tp ${player.name} 20.5 -60 20.5`)
      await until(() => Math.abs(player.bot.entity.position.x - 20.5) < 1, { message: `${player.name} to arrive` })
    }

    async function everythingIsRefused (listener, player, when) {
      const since = listener.now()
      for (const line of [`chat ${when}`, `/me acts ${when}`]) {
        const now = player.now()
        player.say(line)
        await player.sees(NOTICE, { since: now })
      }
      const now = player.now()
      await writeOnSign(player, when)
      await player.sees(NOTICE, { since: now })
      assert.ok(!await isOnSign(when), `the sign says "${when}"`)
      await server.tick()
      assert.ok(!listener.saw(when, since), listener.transcript(since))
    }

    async function everythingWorks (listener, player, when) {
      for (const [line, heard] of [[`chat ${when}`, `chat ${when}`], [`/me acts ${when}`, `acts ${when}`]]) {
        const since = listener.now()
        player.say(line)
        await listener.sees(heard, { since })
      }
      await writeOnSign(player, when)
      await until(() => isOnSign(when), { message: `"${when}" on the sign` })
    }

    async function writeOnSign (player, text) {
      await server.query(`setblock ${SIGN.x} ${SIGN.y} ${SIGN.z} minecraft:air`)
      await server.query(`setblock ${SIGN.x} ${SIGN.y} ${SIGN.z} minecraft:oak_sign`)
      await player.writeOnSign(SIGN, text)
    }

    async function isOnSign (text) {
      return (await server.query(`data get block ${SIGN.x} ${SIGN.y} ${SIGN.z} front_text.messages`)).includes(text)
    }
  })
}
