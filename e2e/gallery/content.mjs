// What the gallery's server is filled with, so that no page is empty: a few weeks of a small server's life.
// Most of it happens for real - commands of staff, console and players - and is then spread over the past.

import { createHash } from 'node:crypto'
import { join } from 'node:path'
import { sleep, until } from '../lib/wait.mjs'

const HOUR = 3_600_000
const DAY = 24 * HOUR

/** The staff member whose menus are shown; everybody else is only looked at. */
export const VIEWER = 'Owner'
export const NETWORK_NAME = 'lobby'

const STAFF = ['Sarah_K', 'Jonas_Mod']
/** Online while the pictures are taken. Alina_B is the first in the list, so hers are the pages that are drawn. */
const ONLINE = [...STAFF, 'Alina_B', 'TomTom42', 'Ben_K', 'Leo2010', 'Paula_R']
/** Were here once. More than one page (36) of them. */
const OFFLINE = [
  'Aaron_W', 'AlexTheMiner', 'Amelie', 'BlockBaron', 'Carla_99', 'CreeperChris', 'DarkRaven', 'DiamondDan', 'Elias_B',
  'EnderEmma', 'Fabian_S', 'FinnTheFox', 'GhastlyGus', 'Greta', 'Hannes', 'IronIda', 'Jannik07', 'JuleBaut', 'Karo_Lina',
  'KnightKai', 'LavaLena', 'Linus_T', 'Lotte', 'Malte', 'MarieCurry', 'Maximilian_HH', 'Nele', 'NetherNils', 'Oskar',
  'PixelPia', 'QuartzQueen', 'RedstoneRon', 'Rike', 'SandyShores', 'SlimeSimon', 'SpeedySven', 'Theo', 'TNT_Tina',
  'UrsulaU', 'VerenaV', 'WitherWill', 'xXGrieferXx', 'Yannick', 'ZoeyZ', 'Zombie_Zack'
]
/** On the other servers of the network. */
const ELSEWHERE = {
  survival: ['Anton', 'BeeKeeper', 'Clara_M', 'DeepslateDave', 'ElytraElla', 'Franz', 'GoldenGabi', 'HoglinHans', 'Ines', 'Jakob_L',
    'Kiki', 'Laura_P', 'MelonMax', 'Nora', 'OceanOle', 'PandaPaul', 'Quentin', 'Robin_H', 'Sophie', 'TridentTim', 'Ute', 'Viktor',
    'Wanda', 'Xaver', 'YaraY', 'Zeno', 'AxolotlAnn', 'BambooBen', 'CoralCora', 'DripstoneDirk', 'EmeraldEva', 'FlintFlo', 'GlowGina',
    'HoneyHugo', 'IceIngo', 'JungleJan', 'KelpKim', 'LanternLea', 'MossMo', 'NetheriteNick'],
  creative: ['BuilderBert', 'ColorCleo', 'DetailDora', 'PlotPeter']
}

/** Every name that can be part of a title. */
export const NAMES = [VIEWER, ...ONLINE, 'Hannah_99', ...OFFLINE, ...Object.values(ELSEWHERE).flat(), 'MissMojang']

/** The id the server gives a name in offline mode. */
export function offlineId (name) {
  const bytes = createHash('md5').update(`OfflinePlayer:${name}`).digest()
  bytes[6] = (bytes[6] & 0x0f) | 0x30
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  return bytes.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
}

/** First visit to the server: everything that ends up in the database. The server is stopped afterwards. */
export async function fill (server) {
  // Before anybody joins, for good: slimes killed the clients, whose menus closed.
  await peaceful(server)
  const now = Date.now()
  await sql(server, 'before.sql', [
    ...OFFLINE.map((name, index) => 'INSERT INTO player_profiles (id, last_known_name, first_join, last_seen) VALUES ' +
      `('${offlineId(name)}', '${name}', ${now - (400 - index * 7) * DAY}, ${now - (index * 31 % 90 + 1) * DAY - index * HOUR})`),
    // The servers of a network share their profiles.
    ...Object.values(ELSEWHERE).flat().map((name, index) => 'INSERT INTO player_profiles (id, last_known_name, first_join, last_seen) VALUES ' +
      `('${offlineId(name)}', '${name}', ${now - (300 - index * 6) * DAY}, ${now - index * 7 * 60_000})`),
    ...[['survival', 100, 19.8, '2.0.0'], ['creative', 60, 16.4, '1.10.0'], ['events', 50, 0, '2.0.0']].map(([name, max, tps, version]) =>
      'INSERT INTO ua_network_servers (name, online_players, max_players, tps, version, started_at, last_seen) VALUES ' +
      `('${name}', ${ELSEWHERE[name]?.length ?? 0}, ${max}, ${tps}, '${version}', ${now - DAY}, ${now})`),
    ...Object.entries(ELSEWHERE).flatMap(([place, names]) => names.map((name, index) =>
      'INSERT INTO ua_network_players (player_id, name, server, joined_at) VALUES ' +
      `('${offlineId(name)}', '${name}', '${place}', ${now - index * 7 * 60_000})`))
  ])

  const players = Object.fromEntries(await Promise.all([VIEWER, ...ONLINE].map(async name =>
    [name, await server.join(name, { op: name === VIEWER || STAFF.includes(name) })])))
  const { Sarah_K: sarah, Jonas_Mod: jonas, Alina_B: alina, TomTom42: tom, Leo2010: leo, Paula_R: paula } = players
  /** One command at a time, each with a tick to be done in - the order is the order in the log. */
  const by = async (player, ...commands) => {
    for (const command of commands) {
      if (player) player.say(`/${command}`)
      else server.console(command)
      await server.tick()
      await sleep(60)
    }
  }

  // Punishments: enough of them for a second page, of every kind, by several people.
  const reasons = ['Griefing', 'Spam', 'Advertising', 'Cheating', 'Harassment', 'Bug Abuse', 'Insulting other players in chat']
  for (const [index, name] of OFFLINE.slice(0, 26).entries()) {
    const reason = reasons[index % reasons.length]
    const command = [`warn ${name} ${reason}`, `tempban ${name} ${index + 1}d ${reason}`, `tempmute ${name} ${index + 2}h ${reason}`][index % 3]
    await by([sarah, jonas, null][index % 3 === 0 ? 0 : index % 2 + 1], command)
  }
  await by(sarah, 'ban xXGrieferXx Griefing the spawn, twice, after a warning', 'ban DarkRaven Cheating', 'ipban CreeperChris 30d Ban evasion with a second account')
  await by(jonas, 'mute BlockBaron Advertising other servers', 'chatmute Theo 14d Spam in the chat', 'tempban Elias_B 90d Bug Abuse', 'punish Lotte spam')
  await by(sarah, 'warn Alina_B Spam', 'tempmute Alina_B 1h Spam in the chat', 'warn Alina_B Insulting other players in chat')
  await by(null, 'unban AlexTheMiner', 'warn WitherWill Harassment', 'tempmute Zombie_Zack 30d Spam')
  await by(players[VIEWER], 'unmute Amelie', 'warn Ben_K Griefing the farm of Alina_B', 'warn Ben_K Not answering to staff')
  await by(sarah, 'kick Paula_R Please update your client')
  await sleep(300)
  await server.join('Paula_R').then(player => { players.Paula_R = player })

  // Reports in every state.
  await by(alina, 'report Ben_K He took the chests out of my farm house', 'report xXGrieferXx griefing at spawn')
  await by(tom, 'report DarkRaven flies without elytra', 'report Leo2010 keeps following me and asks for diamonds')
  await by(leo, 'report TomTom42 insults in private messages', 'report SlimeSimon advertising his own server in the chat')
  await by(players.Paula_R, 'report Ben_K lava in front of my door', 'report TNT_Tina blew up the bridge to the market',
    'report Alina_B sells enchanted books for far too much')
  await by(sarah, 'admin reports resolve 2 Banned for good', 'admin reports claim 4', 'admin reports resolve 3 Banned, thanks for the report')
  await by(jonas, 'admin reports reject 6 It was only a joke between friends', 'admin reports claim 7')

  await by(sarah, 'admin notes Ben_K add Second account of xXGrieferXx? Same way of building, same time of day.',
    'admin notes Ben_K add Talked to him on Discord, says his brother plays on this account as well.')
  await by(sarah, 'admin notes Alina_B add Builds the market with TomTom42.', 'admin notes Alina_B add Wants to become a builder, look at it again in January.')
  await by(jonas, 'admin notes TomTom42 add Friendly, but gets loud quickly.', 'admin notes DarkRaven add Asked for an unban on the forum, declined.')

  await by(players[VIEWER], ...OFFLINE.slice(8, 40).map((name, index) =>
    `admin whitelist add ${name}${index % 4 === 0 ? ` ${index + 7}d` : ''} ${['Friend of the team', 'Applied on the forum', 'Builder', 'Guest for the event'][index % 4]}`))
  await by(players[VIEWER], ...ONLINE.map(name => `admin whitelist add ${name}`), 'admin whitelist add MissMojang',
    'admin whitelist network add Lotte 30d Event guest', 'admin whitelist network add Alina_B')

  // Something of everything else, for the audit log.
  await by(players[VIEWER], 'admin broadcast <green>The market opens at 20:00!', 'admin settings set reports.min-reason-length 4', 'admin settings reset reports.min-reason-length',
    'admin world world border 5000', 'admin world world time day', 'admin world world weather rain', 'admin world world difficulty easy',
    'admin world world gamerule keepInventory true', 'admin world world_nether border 2500', 'gamemode creative Paula_R', 'heal Alina_B', 'feed Alina_B', 'tphere TomTom42',
    'admin maintenance allow Sarah_K', 'admin maintenance allow Jonas_Mod', 'admin maintenance allow Lotte', 'admin chat slow 5s', 'admin alert <gold>Restart of the network at 04:00.',
    'admin nick Notch_Fan own', 'admin nick off', 'speed fly 3 Paula_R')
  await by(sarah, 'heal Ben_K', 'admin chat clear', 'clearinv TomTom42 confirm', 'admin server title <gold>Event | <gray>starts now', 'vanish', 'vanish', 'god', 'god')

  // What the pictures shall find in force.
  await by(sarah, 'tempmute TomTom42 3d Insults in private messages')
  await server.permission('Leo2010', 'nick.use', true)
  await by(leo, 'nick Hannah_99 own')
  await by(jonas, 'freeze Ben_K Wait here please, we need to talk about the farm')
  await sleep(1_000)

  // Until now everything happened within a minute: move it apart, the newest entries stay the newest.
  const apart = (table, column, step, extra = '') =>
    `UPDATE ${table} SET ${column} = ${column} - ((SELECT MAX(id) FROM ${table}) - id) * ${step}${extra}`
  await sql(server, 'after.sql', [
    apart('audit_log', 'occurred_at', 1.7 * HOUR),
    // The time a punishment has left stays; the first ones are long over.
    apart('punishments', 'created_at', 17 * HOUR),
    'UPDATE punishments SET expires_at = expires_at - ((SELECT MAX(id) FROM punishments) - id) * 61200000 WHERE expires_at IS NOT NULL',
    'UPDATE punishments SET revoked_at = created_at + 7200000 WHERE revoked_at IS NOT NULL',
    apart('ua_reports', 'created_at', 11 * HOUR),
    'UPDATE ua_reports SET updated_at = created_at + 2400000 WHERE status <> \'OPEN\'',
    apart('ua_player_notes', 'created_at', 50 * HOUR),
    'UPDATE ua_whitelist SET added_at = added_at - (rowid * 13 % 60) * 86400000',
    'UPDATE player_profiles SET first_join = first_join - (rowid * 17 % 200) * 86400000 WHERE last_seen > first_join - 60000 AND last_seen < first_join + 3600000',
    // Two addresses instead of the one all clients of this test come from.
    `UPDATE ua_player_addresses SET address_hash = 'another' WHERE player_name NOT IN ('Ben_K', 'TomTom42', 'Leo2010')`,
    'INSERT INTO ua_player_addresses (player_id, address_hash, player_name, first_seen, last_seen) SELECT ' +
      `'${offlineId('xXGrieferXx')}', address_hash, 'xXGrieferXx', ${now - 60 * DAY}, ${now - 9 * DAY} FROM ua_player_addresses WHERE player_name = 'Ben_K' LIMIT 1`
  ])
  await server.stop()
}

/** Brings everybody back, in the state they are to be seen in, and puts something into the world. */
export async function populate (server) {
  await server.gallery('world', 'event')
  const players = {}
  await server.permission('Leo2010', 'nick.use', true)
  for (const name of ONLINE) players[name] = await server.join(name, { op: STAFF.includes(name) })
  const run = async (...commands) => { for (const command of commands) await server.query(command) }
  const alina = 'Alina_B'
  await peaceful(server)
  await run(
    ...['helmet', 'chestplate', 'leggings', 'boots'].map((piece, index) => `item replace entity ${alina} armor.${['head', 'chest', 'legs', 'feet'][index]} with diamond_${piece}`),
    `item replace entity ${alina} hotbar.0 with diamond_sword[custom_name={"text":"Farm Defender","color":"aqua"},enchantments={sharpness:4,looting:3}]`,
    `item replace entity ${alina} hotbar.1 with diamond_pickaxe[enchantments={efficiency:5,unbreaking:3}]`,
    `item replace entity ${alina} weapon.offhand with shield`,
    ...[['bread', 32], ['torch', 64], ['oak_log', 64], ['oak_log', 23], ['cobblestone', 64], ['wheat_seeds', 48], ['emerald', 17], ['ender_pearl', 5], ['cooked_beef', 12], ['written_book', 1]]
      .map(([item, count], index) => `item replace entity ${alina} ${index < 3 ? `hotbar.${index + 3}` : `inventory.${index * 2}`} with ${item} ${count}`),
    ...[['diamond', 32], ['netherite_ingot', 3], ['golden_apple', 9], ['shulker_box', 1], ['experience_bottle', 64]].map(([item, count], index) => `item replace entity ${alina} enderchest.${index * 2} with ${item} ${count}`),
    `experience set ${alina} 27 levels`,
    // Inventory backups: carried something while dying, changing worlds, being cleared and entering staff mode.
    'item replace entity Paula_R hotbar.0 with elytra', 'item replace entity Paula_R inventory.3 with firework_rocket 48',
    'item replace entity Ben_K hotbar.0 with tnt 64', 'item replace entity Ben_K inventory.0 with flint_and_steel',
    'item replace entity Jonas_Mod hotbar.0 with iron_sword', 'item replace entity Jonas_Mod inventory.0 with bread 16',
    'execute in minecraft:the_nether run tp Paula_R 0 90 0', 'gamemode creative Paula_R', 'effect give Paula_R glowing 9999',
    ...[['cow', 14], ['sheep', 9], ['chicken', 7], ['villager', 4], ['armor_stand', 6], ['horse', 2], ['minecart', 3], ['item', 0]]
      .flatMap(([type, count]) => Array.from({ length: count }, (_, index) => `summon ${type} ${index % 7 * 3 - 9} -60 ${12 + Math.floor(index / 7) * 3}`)),
    'execute in minecraft:the_nether run summon strider 5 90 5'
  )
  // The effects come after that: they end with a death.
  await run(`admin backup ${alina}`, `damage ${alina} 1000 minecraft:lava`)
  await sleep(1_500)
  await run(`effect give ${alina} speed 600 1`, `effect give ${alina} night_vision infinite`, `effect give ${alina} haste 90`,
    'clearinv Ben_K confirm', `admin restore ${alina} death enderchest`)
  await sleep(500)
  await run('admin world event time night', 'admin world event weather thunder', 'admin world event border 800')
  players.Jonas_Mod.say('/staff')
  await sleep(500)
  // Waits until he leaves staff mode.
  players.Sarah_K.say('/admin restore Jonas_Mod last')
  await sleep(500)
  await sql(server, 'backups.sql', [
    `UPDATE ua_inventory_backups SET created_at = created_at - ((SELECT MAX(id) FROM ua_inventory_backups) - id) * ${5 * HOUR}`,
    `INSERT INTO ua_inventory_handouts (backup_id, ender_chest, slot, times, given_by, given_at) SELECT id, 0, 0, 1, 'Sarah_K', ${Date.now() - HOUR} ` +
      `FROM ua_inventory_backups WHERE player_name = '${alina}' AND cause = 'DEATH' ORDER BY id DESC LIMIT 1`
  ])
  await ensure(players.Sarah_K, 'vanish')
  // Two samples of the performance history, so that its page has averages.
  await sleep(11_000)
  return players
}

/** Turns on what the menus have a switch for: of the viewer, and of the server. */
export async function switchOn (server) {
  await server.gallery('visitor', 'nobody')
  const viewer = await server.join(VIEWER, { op: true })
  for (const command of ['vanish', 'god']) await ensure(viewer, command)
  await run(server, viewer, 'nick Notch_Fan own', 'admin chat lock', 'admin maintenance on Moving to the new version',
    'admin whitelist on', 'admin whitelist network on')
}

/** What is only on until one leaves: to be called for everybody who comes to look. */
export async function switchOnForNow (server, viewer) {
  await server.gallery('visitor', 'nobody')
  await run(server, viewer, 'nocollision', 'staffchat')
  await server.gallery('visitor', VIEWER)
}

export async function switchOff (server) {
  await server.gallery('visitor', 'nobody')
  await run(server, await server.join(VIEWER, { op: true }), 'nick off', 'admin chat unlock', 'admin maintenance off', 'admin whitelist off',
    'admin whitelist network off', 'vanish')
}

/** Nothing spawns by itself. The rule is one of each world. */
async function peaceful (server) {
  for (const world of ['overworld', 'the_nether', 'the_end']) await server.query(`execute in minecraft:${world} run gamerule spawn_mobs false`)
  await server.query('kill @e[type=slime]')
}

async function run (server, player, ...commands) {
  for (const command of commands) {
    player.say(`/${command}`)
    await server.tick()
    await sleep(400)
  }
}

/** Switches a toggle command on if its first answer says it went off. */
async function ensure (player, command) {
  const reply = async () => {
    const since = player.now()
    player.say(`/${command}`)
    await sleep(700)
    return player.transcript(since)
  }
  if (/disabled|off|visible again/i.test(await reply())) await reply()
}

async function sql (server, name, statements) {
  server.write(name, statements.join('\n') + '\n')
  await until(() => server.exists(name))
  await server.gallery('sql', join(server.folder, name).replaceAll('\\', '/'))
}

export const CONFIG = {
  'moderation.alts.enabled': true,
  'reports.cooldown': '0s',
  'reports.max-open-per-player': 0
}
