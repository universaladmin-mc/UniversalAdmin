import { readdirSync } from 'node:fs'
import { join } from 'node:path'
import { parse } from 'yaml'
import { release, releaseBefore } from '../lib/downloads.mjs'
import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

/** What most servers update from. upgrade.test.mjs comes from far back instead. */
const OLD = await releaseBefore(process.env.E2E_PLUGIN_VERSION)
const FOLDER = join('plugins', 'UniversalAdmin')
const FILES = ['punishment-templates.yml', 'blocked-words.txt']

suite('upgrade-previous', { start: false, existing: true }, ({ server, scenario }) => {
  let config, files, belongings, lost

  // Replies of the old version are not compared with texts of the new one: what counts is what it wrote down.
  scenario(`a server on ${OLD} is in use`, async () => {
    server.install(await release(OLD))
    await server.start()
    const admin = await server.join('PrevAdmin', { op: true })
    await admin.run('/admin settings set reports.min-reason-length 7', /7/)
    await admin.run('/admin filter on', /./)
    await until(() => server.config('chat.protection.enabled') === true, { message: 'the chat protection to be on' })
    await admin.run('/admin filter add zonkhead', /zonkhead/)

    const guest = await server.join('PrevGuest')
    await admin.run('/warn PrevGuest prev warning', /PrevGuest/)
    await admin.run('/mute PrevGuest prev mute', /PrevGuest/)
    await admin.run('/admin notes PrevGuest add prev note', /PrevGuest/)
    await guest.run('/report PrevAdmin prev report', /PrevAdmin/)
    const banned = await server.join('PrevBanned')
    await admin.run('/ban PrevBanned 30d prev ban', /PrevBanned/)
    await banned.kicked()

    const unlucky = await server.join('PrevUnlucky')
    lost = await server.equip('PrevUnlucky')
    // Far away, where nobody picks it all up.
    await server.query('tp PrevUnlucky 300 -60 300')
    await until(() => unlucky.bot.entity.position.x > 200, { message: 'the player to be far away' })
    await unlucky.die()

    const star = await server.join('PrevStar', { op: true })
    await star.run('/nick Evening own', /Evening/)
    const staff = await server.join('PrevStaff', { op: true })
    belongings = await server.equip('PrevStaff')
    await staff.run('/staff', /staff mode/i)
    await until(async () => !(await server.nbt('PrevStaff', 'Inventory')).includes('Old Friend'), { message: 'the tools' })
    await server.stop()
    // The log of the old version is not what is tested.
    server.takeProblems()
    config = server.read(join(FOLDER, 'config.yml'))
    files = FILES.map(name => server.read(join(FOLDER, name)))
  })

  scenario('the new version changes no setting, no comment and no other file of the owner', async () => {
    server.install(process.env.E2E_PLUGIN_JAR)
    await server.start()
    const now = server.read(join(FOLDER, 'config.yml'))
    const after = Object.fromEntries(values(parse(now)))
    const changed = values(parse(config)).filter(([path, value]) => after[path] !== value)
    assert.deepEqual(changed.map(([path, value]) => `${path}: ${value} -> ${after[path]}`), [])
    const comments = text => text.split('\n').filter(line => /^\s*#/.test(line)).map(line => line.trim())
    assert.deepEqual(comments(config).filter(line => !comments(now).includes(line)), [])
    assert.deepEqual(FILES.map(name => server.read(join(FOLDER, name))), files)
  })

  scenario('bans, mutes, notes, reports and the history go on', async () => {
    const mod = await server.join('PrevMod', { op: true })
    assert.match((await server.tryJoin('PrevBanned')).refused, /prev ban/)
    const guest = await server.join('PrevGuest')
    await guest.run('hello', t('moderation.enforcement.muted-permanent', 'prev mute'))
    const since = mod.now()
    await mod.run('/history PrevGuest', /prev warning/)
    await mod.sees(/prev mute/, { since })
    await mod.run('/admin notes PrevGuest', /prev note/)
    await mod.run('/admin reports open', t('commands.reports.entry', ANY, 'PrevAdmin', 'PrevGuest', 'prev report', ANY))
    await mod.run('/unmute PrevGuest', t('moderation.result.unmute', 'PrevGuest', 1))
    await mod.run('/unban PrevBanned', t('moderation.result.unban', 'PrevBanned', 1))
    await server.join('PrevBanned')
  })

  scenario('who was in staff mode has everything back, once, and a nick stays', async () => {
    const guest = await server.join('PrevViewer')
    // The stop gave it back, and the inventory still kept in the database is not handed out once more.
    await server.join('PrevStaff')
    assert.deepEqual(await server.belongings('PrevStaff'), belongings)
    await server.query('clear PrevStaff')
    const star = await server.join('PrevStar')
    await until(() => guest.lists('Evening'), { message: 'the nick' })
    assert.ok(!guest.lists('PrevStar') && !guest.saw('PrevStar'), guest.transcript(0))
    await star.run('/unnick', t('nick.cleared', 'Evening'))
    assert.ok(!(await server.nbt('PrevStaff', 'Inventory')).includes('Old Friend'), 'handed out a second time')
  })

  scenario('what a death cost before the update can still be given back', async () => {
    const staff = await server.join('PrevRestorer', { op: true })
    await server.join('PrevUnlucky')
    await server.query('clear PrevUnlucky')
    await staff.run('/admin restore PrevUnlucky death', t('backups.result.restored', ANY, 'PrevUnlucky', t('backups.scope.everything')))
    assert.deepEqual(await server.belongings('PrevUnlucky'), lost)
  })

  scenario('the chat protection still knows its words', async () => {
    const reader = await server.join('PrevReader')
    const writer = await server.join('PrevWriter')
    const since = reader.now()
    writer.say('what a zonkhead you are')
    assert.match(await reader.sees(/what a \S+ you are/, { since }), /what a \*+ you are/)
  })

  scenario('the data was copied once, and the next start has nothing left to do', async () => {
    // The old version may have made copies of its own.
    const made = copies()
    assert.equal(made.filter(name => name.endsWith(`before-${process.env.E2E_PLUGIN_VERSION}`)).length, 1, `copies: ${made}`)
    const before = server.read(join(FOLDER, 'config.yml'))
    await server.restart()
    assert.deepEqual(copies(), made, 'a start of the same version made another copy')
    assert.equal(server.read(join(FOLDER, 'config.yml')), before)
  })

  function copies () {
    return readdirSync(join(server.folder, FOLDER, 'backups'), { withFileTypes: true }).filter(entry => entry.isDirectory()).map(entry => entry.name)
  }
})

/** Every value with its path: [['reports.cooldown', '"30s"'], ...]. */
function values (node, path = '') {
  if (node === null || typeof node !== 'object' || Array.isArray(node)) return [[path, JSON.stringify(node)]]
  return Object.entries(node).flatMap(([key, value]) => values(value, path ? `${path}.${key}` : key))
}
