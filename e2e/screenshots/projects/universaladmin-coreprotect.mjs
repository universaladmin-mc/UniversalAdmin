// The extension for CoreProtect: who did what to a market stall, and how it comes back. All of it really happens - a stall
// is built, wrecked, robbed and repaired by players - and is then moved into the past.

import { join } from 'node:path'
import { DatabaseSync } from 'node:sqlite'
import { sleep, until } from '../../lib/wait.mjs'
import { VIEWER, lookDown, only } from '../content.mjs'
import { EAST, SOUTH } from '../extras.mjs'

const DATABASE = 'plugins/CoreProtect/database.db'
/** Short, so that the line after the ban fits into the chat. */
const GRIEFER = 'Grubb'

/** The corner of the stall, behind the viewer. It is five blocks wide and four deep. */
const [X, Z] = [-334, 932]
const WIDTH = [0, 1, 2, 3, 4]
const DEPTH = [0, 1, 2, 3]
const CHEST = [2, 1, 1]

/** Minutes ago. */
const BUILT = 9 * 24 * 60 + 200
const WRECKED = 3 * 60 + 25
const REPAIRED = 70

/** Everything is counted from the floor of the stall. */
let floor
const at = ([x, y, z]) => [X + x, floor + y, Z + z]

const hold = (server, name, item) => server.query(`item replace entity ${name} hotbar.0 with ${item}`)
const stand = (server, name, [x, y, z]) => server.query(`minecraft:tp ${name} ${X + x} ${floor + y} ${Z + z}`)

/** Somebody at the stall, able to do everything at once. */
async function visit (server, name) {
  const player = await server.join(name)
  await server.run(`gamemode creative ${name}`)
  await stand(server, name, [2.5, 1, 2.5])
  await sleep(1_000)
  return player
}

/** Until the block is what it should be; the server judges what the players do. */
async function done (server, block, kind) {
  await until(async () => /passed/i.test(await server.query(`execute if block ${at(block).join(' ')} ${kind}`)),
    { timeout: 10_000, message: () => `${kind} at ${block}` })
}

async function place (server, player, kind, blocks) {
  await hold(server, player.name, `${kind} 64`)
  for (const [block, against, side] of blocks) {
    player.use(at(against ?? [block[0], block[1] - 1, block[2]]), side)
    await done(server, block, kind)
  }
}

async function dig (server, player, blocks) {
  await hold(server, player.name, 'air')
  for (const block of blocks) {
    player.dig(at(block))
    await done(server, block, 'air')
  }
}

/** Opens a container and moves the stacks in these slots to the other side. */
async function trade (server, player, block, slots) {
  player.use(at(block))
  await until(() => player.window, { timeout: 5_000, message: `${player.name} to open ${block}` })
  for (const slot of slots) {
    player.move(slot)
    await server.tick()
  }
  await sleep(200)
  player.close()
  await sleep(200)
}

/** A level place, and Juniper_B's stall on it. */
async function build (server) {
  const juniper = await server.join('Juniper_B')
  await server.run('gamemode creative Juniper_B', `minecraft:tp Juniper_B ${X + 2} 120 ${Z + 2}`)
  // As soon as the world is there.
  await until(async () => /Teleported/.test(await server.query(`execute positioned ${X + 2} 0 ${Z + 2} positioned over motion_blocking_no_leaves run minecraft:tp Juniper_B ~ ~ ~`)),
    { timeout: 30_000, message: 'the place of the stall' })
  await sleep(500)
  floor = Math.floor(Number(/\[-?[\d.]+d, (-?[\d.]+)d/.exec(await server.query('data get entity Juniper_B Pos'))[1]))
  await server.run(`fill ${X - 3} ${floor - 1} ${Z - 3} ${X + 7} ${floor - 1} ${Z + 6} grass_block`,
    `fill ${X - 3} ${floor} ${Z - 3} ${X + 7} ${floor + 7} ${Z + 6} air`)
  await stand(server, 'Juniper_B', [2.5, 1, 2.5])
  await sleep(500)

  await place(server, juniper, 'oak_planks', WIDTH.flatMap(x => DEPTH.map(z => [[x, 0, z]])))
  const corners = [[0, 0], [4, 0], [0, 3], [4, 3]]
  await place(server, juniper, 'oak_fence', corners.flatMap(([x, z]) => [[[x, 1, z]], [[x, 2, z]]]))
  await place(server, juniper, 'chest', [[CHEST]])
  await place(server, juniper, 'lantern', [[[1, 1, 0]], [[3, 1, 0]]])
  // The roof in stripes, each from its corner on.
  const roof = (kind, columns) => place(server, juniper, kind, columns)
  await roof('red_wool', [[[0, 3, 0]], ...[1, 2, 3].map(z => [[0, 3, z], [0, 3, z - 1], SOUTH])])
  await roof('white_wool', DEPTH.map(z => [[1, 3, z], [0, 3, z], EAST]))
  await roof('red_wool', DEPTH.map(z => [[2, 3, z], [1, 3, z], EAST]))
  await roof('white_wool', DEPTH.map(z => [[3, 3, z], [2, 3, z], EAST]))
  await roof('red_wool', DEPTH.map(z => [[4, 3, z], [3, 3, z], EAST]))

  for (const [slot, item] of ['emerald 24', 'golden_carrot 32', 'bread 48', 'lantern 16', 'iron_ingot 40'].entries()) {
    await server.query(`item replace entity Juniper_B hotbar.${slot} with ${item}`)
  }
  // The hotbar comes after the 27 slots of the chest and those of the bag.
  await trade(server, juniper, CHEST, [54, 55, 56, 57, 58])
}

async function wreck (server) {
  const griefer = await visit(server, GRIEFER)
  await trade(server, griefer, CHEST, [0, 1, 4])
  await dig(server, griefer, [[1, 1, 0], [3, 1, 0]])
  await dig(server, griefer, [0, 2, 4].flatMap(x => DEPTH.map(z => [x, 3, z])).slice(0, 9))
  await dig(server, griefer, [1, 3].flatMap(x => DEPTH.map(z => [x, 3, z])).slice(0, 5))
  await dig(server, griefer, [[0, 2, 0], [0, 1, 0], [4, 2, 0], [4, 1, 0], [0, 2, 3]])
  await dig(server, griefer, [[0, 0, 1], [0, 0, 2], [1, 0, 0], [1, 0, 1], [1, 0, 3], [3, 0, 0], [3, 0, 1], [3, 0, 3], [4, 0, 1], [4, 0, 2], [4, 0, 3]])
  await place(server, griefer, 'cobweb', [[[2, 1, 0]], [[0, 1, 0]], [[4, 1, 0]], [[1, 0, 1]], [[3, 0, 1]], [[4, 0, 2]]])
  await place(server, griefer, 'cobblestone', [[[0, 0, 1]], [[0, 1, 1]], [[0, 2, 1]], [[4, 0, 1]], [[4, 1, 1]]])
}

/** The first things are put right, on the very blocks a rollback is about. */
async function repair (server) {
  const juniper = await visit(server, 'Juniper_B')
  await place(server, juniper, 'spruce_planks', [[[1, 0, 0]], [[3, 0, 0]], [[1, 0, 3]]])
  const hazel = await visit(server, 'Hazel99')
  await place(server, hazel, 'barrel', [[[3, 0, 3]]])
  await hold(server, 'Hazel99', 'bread 23')
  await trade(server, hazel, [3, 0, 3], [54])
}

/** What CoreProtect wrote down since `from`, once it has written all of it. */
async function noted (server, from) {
  const count = () => server.readDatabase(db => ['block', 'container'].map(table => db.prepare(`SELECT count(*) AS n FROM co_${table} WHERE rowid > ?`).get(from[table] ?? 0).n), DATABASE).join()
  let before
  await until(async () => {
    const now = await count()
    const same = now === before
    before = now
    if (!same) await sleep(6_000)
    return same
  }, { timeout: 60_000, message: 'CoreProtect to write everything down' })
  return server.readDatabase(db => Object.fromEntries(['block', 'container'].map(table => [table, db.prepare(`SELECT max(rowid) AS n FROM co_${table}`).get().n ?? 0])), DATABASE)
}

/** Moves what happened into the past; every kind of thing somebody did took a minute or two. */
function backdate (server, chapters) {
  const database = new DatabaseSync(join(server.folder, DATABASE))
  const now = Math.floor(Date.now() / 1000)
  for (const table of ['block', 'container']) {
    let from = 0
    for (const { until: last, minutes } of chapters) {
      const rows = database.prepare(`SELECT rowid AS id, user, type, action FROM co_${table} WHERE rowid > ? AND rowid <= ? ORDER BY rowid`).all(from, last[table])
      let time = now - minutes * 60
      let before
      for (const row of rows) {
        const kind = [row.user, row.type, row.action].join()
        // A chest is emptied faster than a roof.
        if (before && kind !== before) time += table === 'block' ? 95 : 8
        before = kind
        database.prepare(`UPDATE co_${table} SET time = ? WHERE rowid = ?`).run(time, row.id)
      }
      from = last[table]
    }
  }
  database.close()
}

/** From the report about the stall to everything that happened there. */
async function fromReport ({ path, client }) {
  await path('Reports')
  await client.click(GRIEFER)
  await client.screen('Report #')
  await client.click('More (')
  await client.screen('More about')
  await client.click('What happened there?')
  await client.screen('Which report?')
  await client.click('Report #')
  await client.screen('What happened at')
}

/** And on to what a rollback of the griefer would change. */
async function preview (tools) {
  const { client } = tools
  await fromReport(tools)
  await client.click('Roll back')
  await client.form()
  await client.type(GRIEFER, '1d')
  await client.press('Preview')
  await client.screen('Preview')
}

/** The rollback, up to the question about what would be lost for good. */
async function secondQuestion (tools) {
  const { client } = tools
  await preview(tools)
  await client.click('Roll back:')
  await until(() => client.slot('Confirm').catch(() => false), { timeout: 10_000, message: 'the first question' })
  await client.click('Confirm')
  await client.form()
}

const shots = [
  {
    name: '01-what-did-they-do',
    async take ({ menu, client, shot }) {
      await menu(`/admin player ${GRIEFER}`, GRIEFER)
      await client.click('What did they do?')
      await client.screen(`What did ${GRIEFER} do?`)
      await client.hover('Emerald')
      await shot('What did they do?', 'What a player broke, placed, opened and took, newest first. Each entry says when and where.', { featured: true })
    }
  },
  {
    name: '02-what-happened-there',
    async take (tools) {
      const { client, shot } = tools
      await fromReport(tools)
      await client.hover('Bread')
      await shot('What happened there?', 'Everything around one place, whoever did it: the damage, and what others did there since.')
    }
  },
  {
    name: '03-preview',
    async take (tools) {
      const { client, shot } = tools
      await preview(tools)
      await client.hover('Blocks that change')
      await shot('First comes a preview', 'How many blocks come back and how many vanish, and which ones, before anything is changed.')
    }
  },
  {
    name: '04-second-question',
    async take (tools) {
      const { server, client, shot } = tools
      await lookDown(server)
      await secondQuestion(tools)
      await client.away()
      await shot('What would be lost', 'A question of its own if others have built there since, or if something would lose its contents.')
    }
  },
  {
    // Changes the world: the ones before cannot be taken again on the same server afterwards.
    name: '05-way-back',
    async take (tools) {
      const { menu, client, shot } = tools
      await secondQuestion(tools)
      const parts = await client.form()
      await client.press(parts[parts.findIndex(part => part.text === 'Cancel') - 1].text)
      // It says so in the chat; the block log knows as well.
      await sleep(5_000)
      await menu('/admin blocks', 'Block log')
      await client.hover('Rollback #')
      await shot('There is a way back', 'The block log keeps the rollbacks: who, when and where. One click takes one back, with a preview first.')
    }
  },
  {
    name: '06-after-a-ban',
    async take ({ server, chat, shot }) {
      await only(server, 'TomTom42', 'Willow_K')
      await chat(() => server.as(VIEWER, `/ban ${GRIEFER} 7d Griefing the market`))
      await shot('After a ban for griefing', 'Whoever bans for griefing gets two links: what did they do, and roll it back.')
      await server.query(`admin unban ${GRIEFER}`)
    }
  }
]

export default {
  plugins: ['CoreProtect-CE', 'universaladmin-coreprotect'],
  config: { 'reports.cooldown': '0s', 'reports.max-open-per-player': 0 },
  before (server) {
    server.folderFor('plugins/CoreProtect')
    // A file that can be opened while nothing is running.
    server.write('plugins/CoreProtect/config.yml', 'database-type: sqlite\ncheck-updates: false\n')
  },
  async setup (server) {
    const chapters = []
    for (const [happen, minutes] of [[build, BUILT], [wreck, WRECKED], [repair, REPAIRED]]) {
      await happen(server)
      chapters.push({ minutes, until: await noted(server, chapters.at(-1)?.until ?? {}) })
    }
    await server.stop()
    backdate(server, chapters)
    await server.start()
  },
  async populate (server) {
    await stand(server, 'Juniper_B', [2.5, 1, 2.5])
    await sleep(500)
    await server.as('Juniper_B', `/report ${GRIEFER} My market stall is in ruins`)
  },
  shots
}
