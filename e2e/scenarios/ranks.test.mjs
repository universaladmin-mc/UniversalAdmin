import { ANY, appearsIn, assert, stays, suite, t, until } from '../lib/harness.mjs'

/** Everything a click could do to somebody in "Moderate". */
const PUNISHMENTS = ['kick', 'warn', 'mute', 'freeze']

suite('ranks', ({ server, scenario }) => {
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
    assert.notEqual((await menu.find(t('moderation.gui.moderate.history'))).type, 'gray_stained_glass_pane')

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
    await menu.open(t('menu.core.ranks.name'), t('ranks.gui.title'))
    const entry = await menu.find('PageHelper')
    assert.ok(entry.lore.some(line => line.includes('uarank.helper')), entry.lore.join(' | '))

    await owner.run('/admin ranks forget PageHelper', t('ranks.forget.current', 'PageHelper'))
    await helper.quit()
    await owner.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.ranks.name'), t('ranks.gui.title'))
    await menu.click('PageHelper')
    await menu.shown(t('ranks.gui.forget', 'PageHelper'))
    await menu.click(t('gui.confirm'))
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
