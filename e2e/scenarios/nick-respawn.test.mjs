import { readdirSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { gzipSync } from 'node:zlib'
import nbt from 'prismarine-nbt'
import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

// The server writes a player's name down when they respawn and when they leave. A nick must not get there: it ends, or
// somebody else takes it, and a kick or a ban by it would then hit whoever had it before.
const options = { config: { 'chat.protection.enabled': false }, properties: { 'allow-nether': true } }

suite('nick after a death', options, ({ server, scenario }) => {
  async function nicked (real, nick) {
    const star = await server.join(real, { permissions: ['nick.use'] })
    await star.run(`/nick ${nick} own`, t('nick.set-own-skin', nick))
    return star
  }

  /** Somewhere to stand in the Nether, away from the lava. */
  async function platform () {
    const there = line => server.query(`execute in minecraft:the_nether run ${line}`)
    await there('forceload add 0 0')
    await until(async () => !/not loaded/.test(await there('fill -3 99 -3 3 99 3 minecraft:obsidian')), { message: 'the Nether' })
    await there('fill -3 100 -3 3 103 3 minecraft:air')
  }

  /** On the team with every permission but the one to see who is behind a nick. */
  async function unknowing (name) {
    const player = await server.join(name, { op: true })
    await server.permission(name, 'nick.see', false)
    return player
  }

  /** The first answer to `line`, without the name in it. */
  async function answer (player, line, name) {
    const { text } = await player.replyTo(line.replace('NAME', name))
    return text.replaceAll(name, 'NAME').replace(/#\d+/, '#1')
  }

  /** What the server saved about somebody who has left. */
  async function saved (id) {
    const file = readdirSync(server.folder, { recursive: true }).find(path => path.endsWith(`${id}.dat`))
    const path = join(server.folder, file)
    const { parsed, type } = await nbt.parse(readFileSync(path))
    const { bukkit } = parsed.value
    return {
      name: bukkit.value.lastKnownName.value,
      rename (name) {
        bukkit.value.lastKnownName.value = name
        writeFileSync(path, gzipSync(nbt.writeUncompressed(parsed, type)))
      }
    }
  }

  /** The whole answer: the staff read the name in what the others are doing, too, and that may come in between. */
  const done = (what, name, reason) => t(`moderation.result.${what}`, name, reason, ANY, ANY)

  /** The last `count` punishments, as their number and the name they are stored under. */
  const stored = count => server.readDatabase(database => database.prepare('SELECT id, target_last_known_name AS name FROM punishments ORDER BY id').all()).slice(-count)

  scenario('a nick that has ended finds nobody, and whoever has it now is meant', async () => {
    const [REAL, NICK, OTHER] = ['Boris_V', 'Bramble', 'Clara_V']
    const star = await nicked(REAL, NICK)
    const guest = await server.join('Onlooker')
    const mod = await unknowing('Warden')
    const lead = await server.join('Lead', { op: true })
    const since = [guest, mod].map(player => [player, player.packets.now()])

    await star.die()
    await platform()
    await server.query(`execute in minecraft:the_nether run tp ${REAL} 0 100 0`)
    assert.equal(await server.nbt(REAL, 'Dimension'), '"minecraft:the_nether"')
    await star.die()
    await server.tick()
    assert.equal(await server.nbt(REAL, 'Dimension'), '"minecraft:overworld"')
    for (const [player, packets] of since) {
      assert.deepEqual(player.packets.holding(REAL, packets), [], `${player.name} was told the real name`)
      assert.ok(player.lists(NICK), `${player.name} sees them again`)
    }
    assert.equal(await server.nbt(NICK, 'Health'), null, 'the game itself knows nobody by the nick')
    assert.equal(await server.nbt(REAL, 'Health'), '20.0f')
    const heard = star.now()
    guest.say(`/msg ${NICK} are you alright`)
    await star.sees('are you alright', { since: heard })

    await star.run('/unnick', t('nick.cleared', NICK))
    for (const line of ['/msg NAME hi', '/w NAME hi']) {
      assert.equal(await answer(guest, line, NICK), await answer(guest, line, 'Nobody_X'), line)
    }
    for (const line of ['/heal NAME', '/admin info NAME', '/warn NAME hey', '/kick NAME out', '/history NAME']) {
      for (const staff of [mod, lead]) assert.equal(await answer(staff, line, NICK), await answer(staff, line, 'Nobody_X'), line)
    }

    const other = await nicked(OTHER, NICK)
    const told = [star.now(), other.now()]
    guest.say(`/msg ${NICK} welcome`)
    await other.sees('welcome', { since: told[1] })
    await lead.run(`/admin info ${NICK}`, t('commands.info.uuid', other.bot.player.uuid))
    await mod.run(`/heal ${NICK}`, NICK)
    await lead.run(`/warn ${NICK} mind your tone`, done('warn', OTHER, 'mind your tone'))
    await lead.run(`/kick ${NICK} out`, done('kick', OTHER, 'out'))
    await until(() => other.ended, { message: 'the kick' })
    assert.ok(star.online && !star.saw(/welcome|mind your tone/, told[0]), 'whoever had the nick before has nothing to do with it')
    assert.deepEqual(stored(2).map(({ name }) => name), [OTHER, OTHER])
  })

  // The server announces it in the middle of the respawn, on 1.21.7 before any plugin hears of the other world.
  scenario('an advancement for respawning in another world is made by the nick', async () => {
    const [REAL, NICK] = ['Dario_V', 'Dandelion']
    const star = await nicked(REAL, NICK)
    const guest = await server.join('Onlooker')
    await platform()
    await server.query(`execute in minecraft:the_nether run spawnpoint ${REAL} 0 100 0`)
    const [since, packets] = [guest.now(), guest.packets.now()]
    await star.die()
    await guest.sees(`${NICK} has made the advancement [We Need to Go Deeper]`, { since })
    assert.equal(await server.nbt(REAL, 'Dimension'), '"minecraft:the_nether"')
    assert.equal(await server.nbt(NICK, 'Dimension'), null, 'the game itself knows nobody by the nick')
    assert.deepEqual(guest.packets.holding(REAL, packets), [])
  })

  scenario('whoever left under a nick is punished by the real name and found by both', async () => {
    const [REAL, NICK] = ['Ajax_V', 'Thistle']
    const star = await nicked(REAL, NICK)
    const id = star.bot.player.uuid
    const guest = await server.join('Onlooker')
    const mod = await unknowing('Warden')
    const lead = await server.join('Lead', { op: true })
    await star.die()
    await star.quit()

    const data = await saved(id)
    assert.equal(data.name, REAL, 'what other plugins read about somebody offline')
    // A version before 2.6, or a server that crashed, has left it like this.
    data.rename(NICK)

    for (const name of [REAL, NICK]) assert.equal(await answer(guest, '/msg NAME hi', name), await answer(guest, '/msg NAME hi', 'Nobody_X'), name)
    await lead.run(`/admin info ${NICK}`, t('commands.info.header', REAL, ANY))
    await mod.run(`/admin info ${REAL}`, t('commands.info.header', REAL, ANY))
    await mod.run(`/warn ${NICK} not like this`, done('warn', NICK, 'not like this'))
    await mod.run(`/warn ${REAL} not like this`, done('warn', REAL, 'not like this'))
    await lead.run(`/ban ${NICK} enough`, done('ban', REAL, 'enough'))
    const punishments = stored(3)
    assert.deepEqual(punishments.map(({ name }) => name), [REAL, REAL, REAL])

    await lead.run(`/unnick ${REAL}`, t('nick.cleared-other', NICK, REAL))
    assert.equal(await answer(lead, '/history NAME', NICK), await answer(lead, '/history NAME', 'Nobody_X'))
    await mod.run(`/admin punishment ${punishments[2].id}`, REAL)
    await lead.run(`/unban ${REAL}`, t('moderation.result.unban', REAL, ANY))
    await lead.run(`/warn ${REAL} one more`, done('warn', REAL, 'one more'))
    assert.equal(stored(1)[0].name, REAL)
  })

  // Aaron calls himself Zinnia, and there is a Zinnia.
  scenario('the whitelist is one of accounts, and a name belongs to whoever is really called that', async () => {
    const [REAL, NICK] = ['Aaron_V', 'Zinnia']
    const star = await nicked(REAL, NICK)
    const mod = await unknowing('Warden')
    const lead = await server.join('Lead', { op: true })
    await mod.run(`/admin whitelist add ${NICK}`, NICK)
    await star.die()
    await star.quit()

    // For Mojang that would be a stranger.
    await mod.run(`/admin whitelist add ${NICK}`, t('command.error.player-not-found', NICK))
    await lead.run(`/admin whitelist add ${NICK}`, t('whitelist.action.nick-of', NICK, REAL))
    await server.query(`whitelist add ${NICK}`)
    const listed = async () => {
      const since = lead.now()
      await lead.run('/admin whitelist list', t('commands.whitelist.list-entries', ANY))
      return lead.messages.slice(since).map(({ text }) => text).join('\n')
    }
    assert.ok((await listed()).includes(REAL) && (await listed()).includes(NICK))
    await mod.run(`/admin whitelist remove ${NICK}`, NICK)
    assert.ok((await listed()).includes(REAL) && !(await listed()).includes(NICK), 'the account comes first')
    await mod.run(`/admin whitelist remove ${NICK}`, NICK)
    await mod.run(`/admin whitelist remove ${NICK}`, t('commands.whitelist.not-listed', NICK))

    const zinnia = await server.join(NICK)
    await lead.run(`/warn ${REAL} old sins`, done('warn', REAL, 'old sins'))
    await mod.run(`/admin punishment ${stored(1)[0].id}`, REAL)
    await mod.run(`/warn ${NICK} hello`, done('warn', NICK, 'hello'))
    assert.deepEqual(stored(2).map(({ name }) => name), [REAL, NICK])
    const back = await server.join(REAL)
    await back.sees(t('nick.lost-name', NICK), { since: 0 })
    assert.ok(mod.lists(REAL) && zinnia.online)
  })

  scenario('when the server stops nobody sees who was behind a nick', async () => {
    const [REAL, NICK] = ['Edgar_V', 'Elderberry']
    const star = await nicked(REAL, NICK)
    const guest = await server.join('Onlooker')
    await until(() => guest.lists(NICK), { message: 'the nick' })
    const packets = guest.packets.now()
    server.console('stop')
    await server.exited
    // "Edgar_V left the game": older versions say it in the chat when no plugin can change it any more, see nick.md.
    assert.deepEqual(guest.packets.holding(REAL, packets).filter(packet => !packet.startsWith('system_chat')), [])

    await server.start()
    assert.equal((await saved(star.bot.player.uuid)).name, REAL)
    const back = await server.join('Onlooker')
    const later = back.packets.now()
    await server.join(REAL, { permissions: ['nick.use'] })
    await until(() => back.lists(NICK), { message: 'the nick to be back' })
    assert.deepEqual(back.packets.holding(REAL, later), [])
  })
})
