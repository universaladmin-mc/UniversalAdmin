import { ANY, assert, de, sleep, stays, suite, t } from '../lib/harness.mjs'

const warned = reason => t('moderation.notice.warned', ANY, reason)
const HEADER = t('notices.header')
const UNDERSTOOD = t('notices.understood')

// What happens while somebody is offline is told when they play again, once.
suite('waiting-messages', { config: { 'reports.cooldown': '0s' } }, ({ server, scenario }) => {
  /** Joins and leaves again, so that the server knows them. */
  const knows = async name => (await server.join(name)).quit()

  scenario('a warning waits for the player, is confirmed with a click, and staff see that', async () => {
    const mod = await server.join('WaitMod', { op: true })
    await knows('WaitGuest')
    await mod.run('/warn WaitGuest spamming the shop', t('moderation.result.warn', 'WaitGuest', 'spamming the shop'))
    await mod.run('/history WaitGuest', t('commands.history.seen.waiting'))

    let guest = await server.join('WaitGuest')
    // Whoever does not play yet may still have to type a password - auth plugins let a key of the hotbar pass.
    await sleep(3_500)
    guest.bot.setQuickBarSlot(5)
    await stays(() => !guest.saw('spamming the shop'), { duration: 2_000, message: 'nothing is told before the player plays' })
    await guest.walk()
    const told = await guest.sees(warned('spamming the shop'), { since: 0 })
    assert.ok(!told.includes('WaitMod'), `it names the moderator: ${told}`)
    await mod.run('/history WaitGuest', t('commands.history.seen.shown', ANY))

    const clicked = guest.now()
    await guest.clickText(UNDERSTOOD)
    await guest.sees(t('notices.confirmed'), { since: clicked })
    await mod.run('/history WaitGuest', t('commands.history.seen.confirmed', ANY))

    guest = await guest.rejoin()
    await playsForAWhile(guest)
    assert.ok(!guest.saw('spamming the shop'), 'it was told twice')
  })

  scenario('several come in one message, a lifted warning does not, a report brings its answer', async () => {
    const mod = await server.join('ManyMod', { op: true })
    let guest = await server.join('ManyGuest', { language: 'de_de' })
    await server.join('ManyGriefer')
    const since = mod.now()
    await guest.run('/report ManyGriefer broke my house', de('reports.filed', 'ManyGriefer'))
    const id = /#(\d+)/.exec(await mod.sees(t('reports.notify.new', 'ManyGuest', 'ManyGriefer', 'broke my house', ANY), { since }))[1]
    await guest.quit()
    let warning
    for (const reason of ['first reason', 'second reason', 'a mistake']) {
      warning = await mod.run(`/warn ManyGuest ${reason}`, t('moderation.result.warn', 'ManyGuest', reason, ANY, ANY))
    }
    await mod.run(`/admin unwarn ${/#(\d+)/.exec(warning)[1]}`, t('moderation.result.removewarn', 'ManyGuest', ANY))
    await mod.run(`/admin reports resolve ${id}`, t('reports.resolved', id, 'ManyGriefer'))

    guest = await server.join('ManyGuest', { language: 'de_de' })
    await sleep(4_000)
    await guest.walk()
    const message = await guest.sees(de('notices.header'), { since: 0 })
    for (const line of [de('moderation.notice.warned', ANY, 'first reason'), de('moderation.notice.warned', ANY, 'second reason'),
      de('reports.notify.later-resolved', ANY, 'broke my house')]) {
      assert.ok(guest.saw(line), `"${line}" is missing in:\n${message}`)
    }
    assert.ok(!guest.saw('a mistake'), 'a lifted warning was told')
  })

  scenario('whoever is frozen hears it after that, whoever is muted at once', async () => {
    const mod = await server.join('LaterMod', { op: true })
    await knows('LaterGuest')
    await mod.run('/warn LaterGuest rude words', t('moderation.result.warn', 'LaterGuest', 'rude words'))
    const guest = await server.join('LaterGuest')
    await mod.run('/freeze LaterGuest', t('moderation.result.freeze', 'LaterGuest'))
    await mod.run('/mute LaterGuest rude words again', t('moderation.result.mute', 'LaterGuest', ANY, ANY))
    await playsForAWhile(guest)
    assert.ok(!guest.saw(warned('rude words')), 'it was told to somebody who is frozen')
    await mod.run('/unfreeze LaterGuest', t('moderation.result.unfreeze', 'LaterGuest'))
    await guest.walk()
    await guest.sees(warned('rude words'), { since: 0 })
  })

  scenario('it waits through a restart, and whoever was there when it happened is not told again', async () => {
    await knows('RestartGuest')
    await server.command('admin warn RestartGuest building too high', t('moderation.result.warn', 'RestartGuest', 'building too high'))
    let there = await server.join('ThereGuest')
    const since = there.now()
    await server.command('admin warn ThereGuest too loud', t('moderation.result.warn', 'ThereGuest', 'too loud'))
    await there.sees(t('moderation.enforcement.warned', 'too loud'), { since })
    // Warned before their first step, and that step is enough to know that it was they who read it.
    await playsForAWhile(there)
    assert.ok(!there.saw(warned('too loud')), 'it was repeated right away')
    await there.quit()
    await server.restart()

    const guest = await server.join('RestartGuest')
    there = await server.join('ThereGuest')
    await playsForAWhile(there)
    await guest.walk()
    await guest.sees(warned('building too high'), { since: 0 })
    assert.ok(!there.saw('too loud') && !there.saw(HEADER), there.transcript(0))
  })
})

/** Long enough to be told something, with everything that counts as playing. */
async function playsForAWhile (player) {
  await sleep(3_500)
  await player.walk()
  player.say('good evening everybody')
  await sleep(1_500)
}
