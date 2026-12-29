// Who and what is on the pictures: some weeks of a small server's life. All names are made up. Most of it happens for
// real - commands of the team, players who report - and is then spread over the past.

import { createHash } from 'node:crypto'
import { existsSync, readFileSync, writeFileSync } from 'node:fs'
import { join } from 'node:path'
import { sleep } from '../lib/wait.mjs'

const MINUTE = 60_000
const HOUR = 60 * MINUTE
const DAY = 24 * HOUR

/** Whose screen it is. */
export const VIEWER = 'Alex'

/** The team besides the viewer, by rank. */
const TEAM = { Willow_K: 'moderator', Finley: 'helper' }

/**
 * Where everybody stands: x, z, the direction, and up or down. The height is that of the ground. In the pictures with the
 * chat nobody is behind the text, and every name is on the picture.
 */
export const PLACES = {
  Willow_K: [-358.5, 948.5, -110, 0],
  Hazel99: [-360.5, 951.5, -100, 0],
  BlockBaron: [-362.5, 946.5, -80, 0],
  Finley: [-364.5, 943.5, 60, 0],
  TomTom42: [-351.7, 939.7, -50, 0],
  Juniper_B: [-350.4, 939.3, -30, 0]
}
/** The viewer's place: a village above a lake, houses and hills in front, the sun behind. */
export const VIEW = [-346.5, 943.5, 97, 0]

/** How many hours they have played. */
export const HOURS = { Alex: 412, Willow_K: 288, Finley: 97, TomTom42: 63, Juniper_B: 141, BlockBaron: 35, Hazel99: 12 }

/** Were here once. */
const OFFLINE = ['AshTheMiner', 'Bramble_7', 'CobaltFox', 'DustyBoots', 'EmberLyn', 'FrostByte_X', 'GriefLord77', 'Harlow_M', 'IvyStone',
  'LavaLarry', 'MossyOak', 'NightOwl', 'PixelPia', 'QuartzQueen', 'RustyPick', 'SaltyWaves', 'Thistle', 'VelvetAnt']

/** How the schedule calls a server that is not part of a network. */
const SERVER_KEY = 'local'

/** The world: a village on a lake shore. */
export const PROPERTIES = { 'level-seed': 'cherry', 'generate-structures': true, 'allow-nether': true, motd: 'Oakhaven' }

/** The id the server gives a name in offline mode. */
export function offlineId (name) {
  const bytes = createHash('md5').update(`OfflinePlayer:${name}`).digest()
  bytes[6] = (bytes[6] & 0x0f) | 0x30
  bytes[8] = (bytes[8] & 0x3f) | 0x80
  return bytes.toString('hex').replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5')
}

/** The first visit: everything that ends up in the database. The server is stopped afterwards. */
export async function fill (server) {
  const now = Date.now()
  await calm(server)
  await team(server)
  await sql(server, 'before.sql', OFFLINE.map((name, index) => 'INSERT INTO player_profiles (id, last_known_name, first_join, last_seen) VALUES ' +
    `('${offlineId(name)}', '${name}', ${now - (120 - index * 5) * DAY}, ${now - (index * 7 % 23 + 1) * DAY - index * HOUR})`))
  await server.join(VIEWER, { op: true })
  for (const name of Object.keys(PLACES)) await server.join(name)
  const willow = (...commands) => server.as('Willow_K', ...commands)
  const finley = (...commands) => server.as('Finley', ...commands)
  const alex = (...commands) => server.as(VIEWER, ...commands)

  // Inventories to look at later: before a trip, before dying in lava.
  await server.run(...belongings('Juniper_B'))
  await alex('/admin backup Juniper_B')
  await server.run('execute in minecraft:the_nether run minecraft:tp Juniper_B 8 90 8', 'item replace entity Juniper_B inventory.12 with quartz 64')
  await sleep(1_000)
  await server.run('execute in minecraft:overworld run minecraft:tp Juniper_B -349 99 940', 'item replace entity Juniper_B inventory.13 with gold_ingot 11')
  await sleep(1_000)
  await server.query('damage Juniper_B 1000 minecraft:lava')
  await sleep(1_500)
  // What the lava would have burned.
  await server.query('kill @e[type=item]')
  await server.query('kill @e[type=experience_orb]')

  await finley('/warn Bramble_7 Spam in the chat', '/tempmute LavaLarry 2h Insulting other players')
  await willow('/tempban GriefLord77 30d Griefing the market', '/warn DustyBoots Building too close to the spawn', '/ban CobaltFox Cheating')
  await finley('/warn TomTom42 Spam in the chat', '/tempmute TomTom42 1h Spam in the chat')
  await alex('/admin whitelist add PixelPia Builder', '/admin broadcast <gold>The market is open again!')
  await server.as('Hazel99', '/report GriefLord77 took the lanterns from the bridge')
  await willow('/tempmute NightOwl 12h Advertising another server', '/warn TomTom42 Took crops from the farm of Juniper_B')
  await server.as('Juniper_B', '/report TomTom42 took the crops from my farm')
  await willow('/admin reports resolve 1 Banned for 30 days, the lanterns are back', '/admin reports claim 2')
  await willow('/admin reports resolve 2 He gave everything back')
  await willow('/tempban FrostByte_X 7d Flying in survival', '/tempban SaltyWaves 3d Griefing')
  await alex('/unban SaltyWaves', '/admin settings set reports.min-reason-length 5', '/admin world world difficulty easy')
  await finley('/admin notes TomTom42 add Friendly, but gets loud when he loses in the arena.')
  await willow('/admin notes TomTom42 add Talked to him about the farm, he gave the crops back.', '/admin notes Juniper_B add Wants to become a builder.')
  await server.as('BlockBaron', '/report LavaLarry blocks the door of the shop')
  await finley('/admin reports reject 3 Only a joke between friends')
  await willow('/kick Hazel99 Please update your client')
  await sleep(500)
  await server.join('Hazel99')
  await alex('/heal Hazel99', '/admin world world gamerule keep_inventory true', '/admin chat slow 3s', '/admin chat slow off')
  await willow('/tempmute TomTom42 3d Insults in private messages')

  // The chat protection has something to do, too.
  await alex('/admin filter add noob', '/admin filter add loser')
  for (const [name, text] of [['BlockBaron', 'SELLING BRICKS AND STAIRS AT MY SHOP'], ['Hazel99', 'heeeeeeeeello everybody'],
    ['BlockBaron', 'Come to play.example.com, we have free ranks!'], ['BlockBaron', 'join play (dot) example (dot) com now']]) await server.as(name, text)
  await sleep(1_000)

  // Until now everything happened within a minute: move it apart, the newest entries stay the newest.
  const apart = (table, column, step) => `UPDATE ${table} SET ${column} = ${column} - ((SELECT MAX(id) FROM ${table}) - id) * ${Math.round(step)}`
  await sql(server, 'after.sql', [
    apart('audit_log', 'occurred_at', 2.3 * HOUR),
    'UPDATE punishments SET expires_at = expires_at - ((SELECT MAX(id) FROM punishments) - id) * 100000000 - 1500000 WHERE expires_at IS NOT NULL',
    'UPDATE punishments SET created_at = created_at - ((SELECT MAX(id) FROM punishments) - id) * 100000000 - 1500000',
    'UPDATE punishments SET revoked_at = created_at + 7200000 WHERE revoked_at IS NOT NULL',
    apart('ua_inventory_backups', 'created_at', 7 * HOUR),
    apart('ua_chat_violations', 'created_at', 9 * HOUR),
    apart('ua_reports', 'created_at', 31 * HOUR),
    'UPDATE ua_reports SET created_at = created_at - 90000000, updated_at = created_at - 90000000 + 2400000',
    apart('ua_player_notes', 'created_at', 50 * HOUR),
    'UPDATE ua_whitelist SET added_at = added_at - 1036800000',
    `UPDATE ua_staff_ranks SET known_since = known_since - ${40 * DAY}`,
    ...schedule(now),
    ...['Alex', ...Object.keys(PLACES)].map((name, index) => `UPDATE player_profiles SET first_join = first_join - ${(96 - index * 11) * DAY + index * 5 * HOUR} WHERE id = '${offlineId(name)}'`)
  ])
  await server.stop()
  for (const [name, hours] of Object.entries(HOURS)) {
    const file = join(server.folder, 'world', 'players', 'stats', `${offlineId(name)}.json`)
    if (!existsSync(file)) throw new Error(`${name} has no statistics in ${file}`)
    const statistics = JSON.parse(readFileSync(file, 'utf8'))
    ;((statistics.stats ??= {})['minecraft:custom'] ??= {})['minecraft:play_time'] = Math.round((hours + 0.37) * HOUR / 50)
    writeFileSync(file, JSON.stringify(statistics))
  }
}

/** What a player carries who has built a farm for months. */
function belongings (name) {
  const armor = [['head', 'diamond_helmet'], ['chest', 'diamond_chestplate[enchantments={protection:3,unbreaking:2}]'], ['legs', 'iron_leggings'], ['feet', 'diamond_boots[enchantments={feather_falling:4}]']]
  const hotbar = ['diamond_sword[enchantments={sharpness:4,looting:2}]', 'diamond_pickaxe[enchantments={efficiency:4,fortune:3}]', 'diamond_axe', 'iron_hoe', 'bow[enchantments={power:3}]', 'torch 52', 'cooked_beef 31', 'water_bucket', 'ender_pearl 7']
  const bag = ['wheat 64', 'wheat 64', 'wheat_seeds 48', 'carrot 64', 'potato 39', 'bone_meal 22', 'oak_log 64', 'oak_planks 64', 'glass 32', 'diamond 14', 'emerald 23', 'lapis_lazuli 41', null, null,
    'golden_apple 3', 'name_tag 2', 'lead 1', 'saddle 1', 'arrow 64', 'arrow 27', 'cobblestone 64', 'stone_bricks 64', 'lantern 12']
  const chest = ['diamond 32', 'netherite_ingot 2', 'shulker_box', 'totem_of_undying', 'golden_carrot 40', 'enchanted_book 1', 'music_disc_cat']
  return [
    ...armor.map(([slot, item]) => `item replace entity ${name} armor.${slot} with ${item}`),
    `item replace entity ${name} weapon.offhand with shield`,
    ...hotbar.map((item, slot) => `item replace entity ${name} hotbar.${slot} with ${item}`),
    ...bag.flatMap((item, slot) => item ? [`item replace entity ${name} inventory.${slot} with ${item}`] : []),
    ...chest.map((item, slot) => `item replace entity ${name} enderchest.${slot * 2} with ${item}`),
    `experience set ${name} 34 levels`
  ]
}

/** What the server does on its own, and how it went. */
function schedule (now) {
  const at = (days, hour, minute = 0) => {
    const day = new Date(now - days * DAY)
    day.setUTCHours(hour, minute, 0, 0)
    return day.getTime()
  }
  const times = (count, every, run) => Array.from({ length: count }, (_, index) => run(Math.floor(now / every) * every - index * every))
  const tasks = [
    ['Nightly restart', 'daily 04:00', 'restart', { warnings: '15m, 5m, 1m, 10s' },
      [0, 1, 2, 3, 4, 5].map(days => [at(days, 4), 'done', 'server.task.restart.started', '04:00']).filter(([time]) => time < now)
        // Somebody worked late.
        .with(0, [at(now < at(0, 4) ? 1 : 0, 3, 47), 'skipped', 'schedule.result.called-off', 'Willow_K'])],
    ['Tips for players', 'every 20m', 'announcement', { channel: 'chat', order: 'in-turn', min_players: '1', texts: 'Tip: /report <player> <reason> tells the team.\nTip: the market is right behind the bridge.\nTip: lost your things? Ask the team, they can give them back.' },
      times(5, 20 * MINUTE, (time, index) => [time, 'done', 'server.task.announcement.shown', '6'])],
    ['Remove dropped items', 'every 60m', 'clear-entities', { group: 'items', warn_seconds: '30', keep_holders: 'true' },
      times(4, HOUR, time => [time, 'done', 'performance.task.done', String(20 + time / HOUR % 7 * 13)])],
    ['Arena evening', 'weekly fri,sat 18:00', 'announcement', { channel: 'title', order: 'in-turn', min_players: '1', texts: '<gold>The arena is open|<gray>Good luck!' }, []],
    ['Sunday maintenance', 'weekly sun 03:30', 'maintenance', { switch: 'on', kick: 'true', reason: 'Weekly backup' }, []]
  ]
  const text = value => `'${String(value).replaceAll("'", "''")}'`
  return tasks.flatMap(([name, plan, kind, options, runs], index) => [
    'INSERT INTO ua_schedule_tasks (id, name, server, enabled, time_plan, task_kind, task_options, created_by, created_at, updated_at) VALUES ' +
      `(${index + 1}, ${text(name)}, NULL, 1, ${text(plan)}, 'core:${kind}', ${text(JSON.stringify(options))}, '${VIEWER}', ${now - 30 * DAY}, ${now - 30 * DAY})`,
    ...(runs.length ? ['INSERT INTO ua_schedule_state (task_id, server_key, time_plan, last_planned, last_run, last_status, last_result, recent_runs, task_memory) ' +
      `SELECT ${index + 1}, '${SERVER_KEY}', ${text(plan)}, ${runs[0][0]}, ${runs[0][0]}, '${runs[0][1]}', ${text(JSON.stringify(runs[0].slice(2)))}, ` +
      `${text(JSON.stringify(runs.map(([time, ...rest]) => [String(time), ...rest])))}, 0`] : [])
  ])
}

/** The second visit: everybody is where the pictures want them. The viewer comes himself. */
export async function populate (server) {
  await calm(server)
  await team(server)
  await server.query(`op ${VIEWER}`)
  for (const [name, place] of Object.entries(PLACES)) {
    await server.join(name)
    await put(server, name, place)
  }
  await server.run(
    'item replace entity Willow_K armor.chest with leather_chestplate[dyed_color=3949738]',
    'item replace entity Juniper_B weapon.mainhand with iron_hoe',
    'item replace entity BlockBaron weapon.mainhand with bricks 32',
    'item replace entity Hazel99 weapon.mainhand with fishing_rod',
    'item replace entity TomTom42 armor.chest with iron_chestplate',
    'item replace entity TomTom42 armor.feet with iron_boots',
    'item replace entity TomTom42 hotbar.0 with iron_sword',
    'item replace entity TomTom42 hotbar.1 with iron_pickaxe[enchantments={efficiency:3,unbreaking:2}]',
    'item replace entity TomTom42 hotbar.2 with bow',
    ...[['bread', 14], ['torch', 41], ['oak_log', 64], ['cobblestone', 64], ['wheat', 37], ['carrot', 22], ['emerald', 9], ['arrow', 48], ['oak_sapling', 6], ['raw_iron', 18]]
      .map(([item, count], index) => `item replace entity TomTom42 ${index < 2 ? `hotbar.${index + 3}` : `inventory.${[0, 1, 4, 5, 9, 11, 18, 20][index - 2]}`} with ${item} ${count}`),
    'experience set TomTom42 17 levels'
  )
}

/** Something in the hotbar, for the pictures on which the viewer is not a spectator. */
export async function equip (server) {
  for (const [slot, item] of ['iron_sword', 'iron_pickaxe', 'iron_axe', 'bow', 'lantern 12', 'torch 48', 'bread 23', 'oak_planks 64', 'map'].entries()) {
    await server.query(`item replace entity ${VIEWER} hotbar.${slot} with ${item}`)
  }
}

/** The viewer arrived: also to his place, with a clean screen. */
export async function welcome (server) {
  await put(server, VIEWER, VIEW)
  // Neither hearts nor hand nor an empty hotbar.
  await server.run(`gamemode spectator ${VIEWER}`)
}

/** Everybody who is not in the picture stands behind the viewer. */
export async function only (server, ...names) {
  for (const [name, place] of Object.entries(PLACES)) await put(server, name, names.includes(name) ? place : [-336.5, 946.5, 0, 0])
}

/** Grass and earth behind the grey text of a dialog, not the sky, and nobody. */
export async function lookDown (server) {
  await only(server)
  await server.query(`execute as ${VIEWER} at @s run minecraft:tp @s ~ ~2 ~ 105 38`)
}

export async function put (server, name, [x, z, yaw, pitch]) {
  await server.query(`execute positioned ${x} 0 ${z} positioned over motion_blocking_no_leaves run minecraft:tp ${name} ~ ~ ~ ${yaw} ${pitch}`)
}

async function team (server) {
  for (const [name, rank] of Object.entries({ [VIEWER]: 'owner', ...TEAM })) await server.query(`e2e permission ${name} uarank.${rank} true`)
}

/** A morning that stays one, without monsters and without rain. */
async function calm (server) {
  await server.run('gamerule advance_time false', 'gamerule advance_weather false', 'gamerule locator_bar false', 'gamerule send_command_feedback false', 'gamerule show_advancement_messages false', 'time set 2000', 'weather clear', `setworldspawn ${Math.floor(VIEW[0])} 100 ${Math.floor(VIEW[1])}`)
  for (const world of ['overworld', 'the_nether', 'the_end']) await server.query(`execute in minecraft:${world} run gamerule spawn_mobs false`)
}

async function sql (server, name, statements) {
  const file = join(server.folder, name)
  server.write(name, statements.join('\n'))
  await server.gallery('sql', file)
}
