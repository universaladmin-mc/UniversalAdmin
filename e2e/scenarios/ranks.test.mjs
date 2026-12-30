import { join } from 'node:path'
import { DatabaseSync } from 'node:sqlite'
import { ANY, appearsIn, assert, stays, suite, t, until } from '../lib/harness.mjs'

/** Everything a click could do to somebody in "Moderate". */
const PUNISHMENTS = ['kick', 'warn', 'mute', 'freeze']

suite('ranks', { config: { 'ranks.protect-operators': true } }, ({ server, scenario }) => {
  /** One line, like /lp user <name> permission set uarank.<rank>. */
  const rank = (name, rank, value = true) => server.query(`e2e permission ${name} uarank.${rank} ${value}`)
  const staff = async (name, itsRank) => {
    await rank(name, itsRank)
    return server.join(name)
  }

  scenario('one permission makes somebody a helper, who can do what helpers do', async () => {
    const helper = await staff('OneHelper', 'helper')
    const guest = await server.join('OneGuest')
    await helper.run('/warn OneGuest spam', t('moderation.result.warn', 'OneGuest', 'spam'))
    await helper.run('/mute OneGuest spam', t('moderation.result.mute', 'OneGuest', 'spam'))
    await helper.run('/kick OneGuest spam', t('moderation.result.kick', 'OneGuest', 'spam'))
    await guest.kicked()
    // Not a moderator: the command is not even known to them.
    const since = helper.now()
    helper.say('/ban OneGuest spam')
    await server.tick()
    assert.ok(!helper.saw(t('moderation.result.ban', 'OneGuest', ANY), since))
    assert.equal((await server.tryJoin('OneGuest')).refused, null)
  })

  scenario('a helper cannot act against a moderator, nor a moderator against another one', async () => {
    const helper = await staff('UpHelper', 'helper')
    const moderator = await staff('UpMod', 'moderator')
    const colleague = await staff('UpMod2', 'moderator')
    await helper.run('/kick UpMod bye', t('ranks.refused.higher', 'UpMod'))
    await helper.run('/warn UpMod bye', t('ranks.refused.higher', 'UpMod'))
    await helper.run('/admin freeze UpMod', t('ranks.refused.higher', 'UpMod'))
    await moderator.run('/ban UpMod2 bye', t('ranks.refused.equal', 'UpMod2'))
    await stays(() => moderator.online && colleague.online, { message: 'both to stay' })

    await moderator.run('/kick UpHelper bye', t('moderation.result.kick', 'UpHelper', 'bye'))
    await helper.kicked()
  })

  scenario('an operator is protected from everybody but operators, without having a rank', async () => {
    const owner = await server.join('OpOwner', { op: true })
    const other = await server.join('OpOther', { op: true })
    const moderator = await staff('OpMod', 'moderator')
    const byHand = await server.join('OpByHand', { permissions: ['moderation.kick', 'moderation.ban'] })
    await moderator.run('/ban OpOwner bye', t('ranks.refused.higher', 'OpOwner'))
    await byHand.run('/kick OpOwner bye', t('ranks.refused.operator', 'OpOwner'))
    await stays(() => owner.online, { message: 'the operator to stay' })

    await other.run('/kick OpOwner bye', t('moderation.result.kick', 'OpOwner', 'bye'))
    await owner.kicked()
    await server.command('kick OpOther bye', t('moderation.result.kick', 'OpOther', 'bye'))
    await other.kicked()
  })

  scenario('an operator with a rank is what the rank says, and the list points it out', async () => {
    await rank('AlexOp', 'admin')
    const alex = await server.join('AlexOp', { op: true })
    const colleague = await staff('AlexAdmin', 'admin')
    await colleague.run('/kick AlexOp bye', t('ranks.refused.equal', 'AlexOp'))
    await alex.run('/kick AlexAdmin bye', t('ranks.refused.equal', 'AlexAdmin'))

    const list = async () => {
      const since = alex.now()
      await alex.run('/admin ranks', t('ranks.list.how', ANY))
      return expected => alex.saw(expected, since)
    }
    const heldDown = t('ranks.advice.operator', 'AlexOp', t('ranks.standing.admin'))
    const before = await list()
    assert.ok(before(heldDown) && before(t('ranks.advice.no-owner')) && before(t('ranks.advice.owner-instead')), alex.transcript(0))
    assert.ok(before(t('ranks.list.how-owner', 'uarank.owner')))

    // What the list recommends helps.
    await rank('AlexOp', 'owner')
    await until(async () => {
      const after = await list()
      return !after(heldDown) && !after(t('ranks.advice.no-owner'))
    }, { timeout: 15_000, message: 'the advice to be gone' })
    await alex.run('/kick AlexAdmin bye', t('moderation.result.kick', 'AlexAdmin', 'bye'))
    await colleague.kicked()
  })

  scenario('the note an admin wrote is not deleted by a helper', async () => {
    const admin = await staff('NoteAdmin', 'admin')
    const helper = await staff('NoteHelper', 'helper')
    const added = await admin.run('/admin notes NoteHelper add gives items to friends', t('moderation.notes.added', 'NoteHelper', ANY))
    const id = /#(\d+)/.exec(added)[1]
    // About themselves they are not even told that there is one.
    await helper.run(`/admin notes remove ${id}`, t('moderation.notes.not-found', id))
    await server.join('NotePlayer')
    const other = await admin.run('/admin notes NotePlayer add builds too close', t('moderation.notes.added', 'NotePlayer', ANY))
    await helper.run(`/admin notes remove ${/#(\d+)/.exec(other)[1]}`, t('ranks.refused.undo', 'NoteAdmin'))
    await admin.run('/admin notes NoteHelper', t('moderation.notes.entry', id, 'gives items to friends', 'NoteAdmin', ANY))
    await admin.run(`/admin notes remove ${id}`, t('moderation.notes.removed', id, 'NoteHelper'))
    await until(() => server.readDatabase(database => database.prepare(
      'SELECT old_value FROM audit_log WHERE old_value IS NOT NULL').all())
      .some(entry => entry.old_value === 'gives items to friends'), { message: 'the text in the audit log' })
  })

  scenario('a refusal does not tell who plays under a nick', async () => {
    await rank('HiddenBoss', 'owner')
    const owner = await server.join('HiddenBoss', { op: true })
    const helper = await staff('NickHelper', 'helper')
    await owner.run('/nick Moonlight own', t('nick.set-own-skin', 'Moonlight'))
    await until(() => helper.lists('Moonlight'), { message: 'the nick' })
    const since = helper.now()
    const refused = t('ranks.refused.higher', t('ranks.refused.somebody'))
    await helper.run('/warn Moonlight bye', refused)
    assert.ok(!helper.saw('HiddenBoss', since), helper.transcript(since))
    const typed = helper.now()
    await helper.run('/warn HiddenBoss bye', /./)
    assert.ok(!helper.saw('Moonlight', typed), helper.transcript(typed))
    await owner.run('/unnick', t('nick.cleared', 'Moonlight'))
  })

  scenario('a rank counts while its owner is offline, also after a restart', async () => {
    let helper = await staff('AwayHelper', 'helper')
    const moderator = await staff('AwayMod', 'moderator')
    await server.join('AwayOp', { op: true }).then(player => player.quit())
    await moderator.quit()
    await helper.run('/warn AwayMod bye', t('ranks.refused.higher', 'AwayMod'))

    await server.restart()
    // The stand-in for the permission plugin has forgotten everybody by now, AwayMod too.
    helper = await staff('AwayHelper', 'helper')
    await helper.run('/warn AwayMod bye', t('ranks.refused.higher', 'AwayMod'))
    await helper.run('/warn AwayOp bye', t('ranks.refused.higher', 'AwayOp'))

    const owner = await server.join('AwayOwner', { op: true })
    await owner.run('/admin ranks', t('ranks.list.entry', 'AwayMod', t('ranks.standing.moderator'), ANY,
      t('ranks.source.permission', 'uarank.moderator'), ANY))
    await owner.run('/ban AwayMod bye', t('moderation.result.ban', 'AwayMod', 'bye'))
    assert.match((await server.tryJoin('AwayMod')).refused, /bye/)
  })

  scenario('what a higher rank decided is not lifted by a lower one', async () => {
    const admin = await staff('LiftAdmin', 'admin')
    const moderator = await staff('LiftMod', 'moderator')
    const colleague = await staff('LiftMod2', 'moderator')
    const guest = await server.join('LiftGuest')
    await admin.run('/mute LiftGuest insults', t('moderation.result.mute', 'LiftGuest', 'insults'))
    await moderator.run('/unmute LiftGuest', t('ranks.refused.undo', 'LiftAdmin'))
    await admin.run('/unmute LiftGuest', t('moderation.result.unmute', 'LiftGuest', 1))

    await moderator.run('/mute LiftGuest insults', t('moderation.result.mute', 'LiftGuest', 'insults'))
    await colleague.run('/unmute LiftGuest', t('moderation.result.unmute', 'LiftGuest', 1))
    assert.ok(guest.online)
  })

  // Every client here plays from the same address.
  scenario('an IP ban does not lock out somebody of a higher rank who shares the address', async () => {
    const moderator = await staff('IpMod', 'moderator')
    const guest = await server.join('IpGuest')
    const admin = await staff('IpAdmin', 'admin')
    await moderator.run('/ipban IpGuest cheating', t('moderation.action.ipban-shared-address'))
    await stays(() => guest.online && admin.online, { message: 'both to stay' })

    await admin.quit()
    await moderator.run('/ipban IpGuest cheating', t('moderation.result.ipban', 'IpGuest', 'cheating'))
    await guest.kicked()
    await moderator.run('/unban IpGuest', t('moderation.result.unban', 'IpGuest', 1))
  })

  scenario('in the menu, what would be refused is grey and says why', async () => {
    const helper = await staff('MenuHelper', 'helper')
    const moderator = await staff('MenuMod', 'moderator')
    await server.join('MenuGuest')

    const menu = await helper.open('/admin moderate MenuMod', t('moderation.gui.moderate.title', 'MenuMod'))
    for (const type of PUNISHMENTS) {
      const button = await menu.find(t(`moderation.gui.moderate.${type}`))
      assert.equal(button.type, 'gray_stained_glass_pane', type)
      assert.ok(button.lore.some(line => appearsIn(t('ranks.refused.higher', 'MenuMod'), line)), button.lore.join(' | '))
    }
    await menu.click(t('moderation.gui.moderate.kick'))
    await stays(() => moderator.online && !helper.form, { message: 'nothing to happen' })
    // Looking is not refused.
    assert.notEqual((await menu.find(t('moderation.gui.moderate.history-count', ANY))).type, 'gray_stained_glass_pane')

    await helper.open('/admin moderate MenuGuest', t('moderation.gui.moderate.title', 'MenuGuest'))
    assert.notEqual((await menu.find(t('moderation.gui.moderate.kick'))).type, 'gray_stained_glass_pane')
    await menu.click(t('moderation.gui.moderate.kick'))
    await helper.asked()
  })

  scenario('the backups of a higher rank can be looked at, not given out or taken', async () => {
    const moderator = await staff('BackupMod', 'moderator')
    await staff('BackupAdmin', 'admin')
    await server.join('BackupGuest')
    const menu = await moderator.open('/admin backups BackupAdmin', t('backups.gui.list.title-of', 'BackupAdmin'))
    const refused = await menu.find(t('backups.gui.list.create'))
    assert.equal(refused.type, 'gray_stained_glass_pane')
    assert.ok(refused.lore.some(line => appearsIn(t('ranks.refused.higher', 'BackupAdmin'), line)), refused.lore.join(' | '))

    await moderator.open('/admin backups BackupGuest', t('backups.gui.list.title-of', 'BackupGuest'))
    assert.notEqual((await menu.find(t('backups.gui.list.create'))).type, 'gray_stained_glass_pane')
  })

  scenario('the page shows who has which rank, and forgets who lost it while offline', async () => {
    const owner = await server.join('PageOwner', { op: true })
    const helper = await staff('PageHelper', 'helper')
    const menu = await owner.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('team.help.button'), t('team.help.title'))
    await menu.open(t('team.help.ranks'), t('ranks.gui.title'))
    const entry = await menu.find('PageHelper')
    assert.ok(entry.lore.some(line => line.includes('uarank.helper')), entry.lore.join(' | '))

    await owner.run('/admin ranks forget PageHelper', t('ranks.forget.current', 'PageHelper'))
    await helper.quit()
    await owner.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('team.help.button'), t('team.help.title'))
    await menu.open(t('team.help.ranks'), t('ranks.gui.title'))
    await menu.click('PageHelper')
    await menu.shown(t('ranks.gui.forget', 'PageHelper'))
    await menu.click(t('ranks.gui.forget-yes'))
    await owner.sees(t('ranks.forget.done', 'PageHelper'), { since: 0 })
    await owner.run('/admin ranks forget PageHelper', t('ranks.forget.unknown', 'PageHelper'))
  })

  scenario('a rank that is taken away is gone within seconds', async () => {
    const owner = await server.join('LostOwner', { op: true })
    const former = await staff('LostMod', 'moderator')
    const helper = await staff('LostHelper', 'helper')
    await helper.run('/kick LostMod bye', t('ranks.refused.higher', 'LostMod'))
    await rank('LostMod', 'moderator', false)
    await until(async () => {
      const since = owner.now()
      await owner.run('/admin ranks', t('ranks.list.how', ANY))
      return !owner.saw('LostMod', since)
    }, { timeout: 15_000, message: 'LostMod to leave the list' })
    await former.quit()
    await helper.run('/warn LostMod bye', t('moderation.result.warn', 'LostMod', 'bye'))
  })
})

const inExtensions = (rank, extension) => t('ranks.extensions.entry', t(`ranks.standing.${rank}`), t(`team.extensions.${extension}.${rank}`))
/** What CoreProtect's extension brings: the scenarios cannot install it, so the helper registers it. */
const COREPROTECT = ['lookup', 'containers', 'teleport', 'rollback', 'rollback.everybody'].map(node => `universaladmin.coreprotect.${node}`)

suite('ranks-in-extensions', { config: { 'ranks.rights-version': '2.6' } }, ({ server, scenario }) => {
  const may = async (name, node) => (await server.query(`e2e may ${name} universaladmin.${node}`)).includes(`${node}: true`)
  const staff = async (name, rank) => {
    await server.query(`e2e permission ${name} uarank.${rank} true`)
    return server.join(name)
  }

  scenario('nothing is told about extensions that are not there, and their permissions do no harm', async () => {
    const owner = await staff('ExtOwner', 'owner')
    const since = owner.now()
    await owner.run('/admin ranks', t('ranks.list.how', ANY))
    assert.ok(!owner.saw(t('ranks.extensions.header'), since) && !owner.saw(t('ranks.rights.older', ANY), since), owner.transcript(since))
    const menu = await owner.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('team.help.button'), t('team.help.title'))
    const helper = await menu.find(t('team.help.role.helper.name'))
    assert.ok(!helper.lore.some(line => /CoreProtect|WorldGuard|Voice Chat/.test(line)), helper.lore.join(' | '))
    await menu.open(t('team.help.ranks'), t('ranks.gui.title'))
    assert.ok(!menu.item(t('ranks.extensions.header')))
  })

  scenario('with an extension the ranks may use it, each as far as it goes, and it is told what they may', async () => {
    await server.query(`e2e knows ${COREPROTECT.join(' ')}`)
    const owner = await staff('ExtOwner2', 'owner')
    await staff('ExtHelper', 'helper')
    await staff('ExtMod', 'moderator')
    await staff('ExtAdmin', 'admin')
    await server.join('ExtGuest')
    const allowed = { ExtGuest: 0, ExtHelper: 1, ExtMod: 3, ExtAdmin: 4, ExtOwner2: 5 }
    for (const [name, count] of Object.entries(allowed)) {
      for (const [index, node] of COREPROTECT.entries()) {
        assert.equal(await may(name, node.replace('universaladmin.', '')), index < count, `${name} ${node}`)
      }
    }
    assert.ok(!await may('ExtAdmin', 'vault.give') && !await may('ExtAdmin', 'worldguard.flags'))

    const since = owner.now()
    await owner.run('/admin ranks', t('ranks.list.how', ANY))
    for (const rank of ['helper', 'moderator', 'admin', 'owner']) {
      assert.ok(owner.saw(inExtensions(rank, 'coreprotect'), since), owner.transcript(since))
    }
    assert.ok(!owner.saw('Vault', since) && !owner.saw('WorldGuard', since), owner.transcript(since))

    const menu = await owner.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('team.help.button'), t('team.help.title'))
    const role = await menu.find(t('team.help.role.admin.name'))
    assert.ok(appearsIn(t('team.extensions.coreprotect.admin'), role.lore.join(' ')), role.lore.join(' | '))
    await menu.open(t('team.help.ranks'), t('ranks.gui.title'))
    const extensions = await menu.find(t('ranks.extensions.header'))
    for (const rank of ['helper', 'moderator', 'admin', 'owner']) {
      assert.ok(appearsIn(inExtensions(rank, 'coreprotect'), extensions.lore.join(' ')), extensions.lore.join(' | '))
    }
  })
})

// What another server of a network wrote down, on a server that was updated: operators are not protected there.
suite('ranks-elsewhere', { config: { 'ranks.protect-operators': false } }, ({ server, scenario }) => {
  const rank = (name, rank) => server.query(`e2e permission ${name} uarank.${rank} true`)
  const staff = async (name, itsRank) => {
    await rank(name, itsRank)
    return server.join(name)
  }

  /** As if `name` had been seen on the server "survival" as `standing`. */
  function seenOnSurvival (name, standing) {
    const database = new DatabaseSync(join(server.folder, 'plugins', 'UniversalAdmin', 'data.db'), { timeout: 10_000 })
    try {
      const known = database.prepare('SELECT * FROM ua_staff_ranks WHERE name = ?').get(name)
      const row = { ...known, server: 'server:survival', standing }
      const columns = Object.keys(row)
      database.prepare(`INSERT INTO ua_staff_ranks (${columns.join(', ')}) VALUES (${columns.map(() => '?').join(', ')})`)
        .run(...Object.values(row))
    } finally {
      database.close()
    }
  }

  // This server was updated: its ranks have what they had in 2.3.
  scenario('an update alone lets no rank use an extension, and /admin ranks says how to', async () => {
    await server.query(`e2e knows ${COREPROTECT.join(' ')}`)
    const owner = await staff('OldOwner', 'owner')
    assert.match(await server.query('e2e may OldOwner universaladmin.coreprotect.lookup'), /: false/)
    const since = owner.now()
    await owner.run('/admin ranks', t('ranks.list.how', ANY))
    assert.ok(owner.saw(t('ranks.rights.older', '2.3'), since) && owner.saw(t('ranks.rights.how', '2.6'), since), owner.transcript(since))
    assert.ok(!owner.saw(t('ranks.extensions.header'), since), owner.transcript(since))
    await owner.quit()
  })

  scenario('an admin who is an operator on another server keeps the protection of the rank', async () => {
    await (await staff('BothAdmin', 'admin')).quit()
    await (await staff('FormerAdmin', 'helper')).quit()
    await server.stop()
    seenOnSurvival('BothAdmin', 'OPERATOR')
    seenOnSurvival('FormerAdmin', 'ADMIN')
    await server.start()

    const moderator = await staff('BothMod', 'moderator')
    await moderator.run('/warn BothAdmin bye', t('ranks.refused.higher', 'BothAdmin'))
    const admin = await staff('BothAdmin', 'admin')
    await moderator.run('/kick BothAdmin bye', t('ranks.refused.higher', 'BothAdmin'))
    await stays(() => admin.online, { message: 'the admin to stay' })
  })

  scenario('what another server still has written down about a former admin can be struck off', async () => {
    const helper = await staff('FormerAdmin', 'helper')
    const admin = await staff('OtherAdmin', 'admin')
    const operator = await server.join('PlainOp', { op: true })
    await admin.run('/kick FormerAdmin bye', t('ranks.refused.equal', 'FormerAdmin'))
    await admin.run('/admin ranks forget FormerAdmin', t('ranks.refused.equal', 'FormerAdmin'))
    await server.command('admin ranks forget FormerAdmin', t('ranks.forget.done-others', 'FormerAdmin'))
    await server.command('admin ranks forget FormerAdmin', t('ranks.forget.current', 'FormerAdmin'))
    await admin.run('/kick FormerAdmin bye', t('moderation.result.kick', 'FormerAdmin', 'bye'))
    await helper.kicked()
    // An operator without a rank is not protected here.
    await admin.run('/kick PlainOp bye', t('moderation.result.kick', 'PlainOp', 'bye'))
    await operator.kicked()
  })

  scenario('if the ranks cannot start, the console and /admin ranks say that nobody is protected', async () => {
    await server.stop()
    const database = new DatabaseSync(join(server.folder, 'plugins', 'UniversalAdmin', 'data.db'))
    // Its table can neither be read nor created: the name is taken by something else.
    database.exec("DROP TABLE ua_staff_ranks; DELETE FROM ua_extension_migrations WHERE namespace = 'core:ranks'")
    database.exec('CREATE INDEX ua_staff_ranks ON ua_extension_migrations (applied_at)')
    database.close()
    server.allowError(/ranks|ua_staff_ranks|STAFF RANKS/i)
    const since = server.log.length
    await server.start()
    await server.logged('THE STAFF RANKS ARE NOT RUNNING', { since })
    const operator = await server.join('BrokenOp', { op: true })
    await operator.run('/admin ranks', t('ranks.not-running'))
    // Everything else works.
    await server.join('BrokenGuest')
    await operator.run('/warn BrokenGuest spam', t('moderation.result.warn', 'BrokenGuest', 'spam'))
  })
})
