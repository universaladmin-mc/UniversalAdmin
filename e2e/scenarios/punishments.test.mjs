import { ANY, appearsIn, assert, sleep, suite, t, until } from '../lib/harness.mjs'

suite('punishments', ({ server, scenario }) => {
  scenario('a warning reaches the player, the other staff and the history, and can be taken back', async () => {
    const mod = await server.join('WarnMod', { op: true })
    const helper = await server.join('WarnHelper', { op: true })
    const guest = await server.join('WarnGuest')
    const before = { helper: helper.now(), guest: guest.now() }
    const reply = await mod.run('/warn WarnGuest spamming the chat', t('moderation.result.warn', 'WarnGuest', 'spamming the chat'))
    await guest.sees(t('moderation.enforcement.warned', 'spamming the chat'), { since: before.guest })
    await helper.sees(t('moderation.notify.warn', 'WarnMod', 'WarnGuest', 'spamming the chat'), { since: before.helper })
    assert.ok(!guest.saw(t('moderation.notify.warn', 'WarnMod', 'WarnGuest', ANY)), 'the staff message is for staff only')

    await mod.run('/checkban WarnGuest', t('commands.check.warnings', 1))
    const id = /#(\d+)/.exec(reply)[1]
    await mod.run(`/unwarn ${id}`, t('moderation.result.removewarn', 'WarnGuest', id))
    await mod.run('/checkban WarnGuest', t('commands.check.warnings', 0))
    await mod.run('/history WarnGuest', t('commands.history.entry', id, t('moderation.type.warn'), 'spamming the chat', 'WarnMod', ANY,
      t('commands.history.status-revoked', 'WarnMod')))
  })

  scenario('a mute silences the chat until it is lifted, also after rejoining', async () => {
    const mod = await server.join('MuteMod', { op: true })
    let guest = await server.join('MuteGuest')
    const heard = mod.sees('hello before')
    guest.say('hello before')
    await heard

    let since = guest.now()
    await mod.run('/mute MuteGuest insults', t('moderation.result.mute', 'MuteGuest', 'insults'))
    await guest.sees(t('moderation.enforcement.muted-permanent', 'insults'), { since })
    await silent(mod, guest, 'hello muted', t('moderation.enforcement.muted-permanent', 'insults'))

    guest = await guest.rejoin()
    await silent(mod, guest, 'hello again', t('moderation.enforcement.muted-permanent', 'insults'))

    await mod.run('/unmute MuteGuest', t('moderation.result.unmute', 'MuteGuest', 1))
    since = mod.now()
    guest.say('hello after')
    await mod.sees('hello after', { since })
  })

  scenario('a temporary mute ends on its own', async () => {
    const mod = await server.join('TempMuteMod', { op: true })
    const guest = await server.join('TempMuteGuest')
    await mod.run('/tempmute TempMuteGuest 5s calm down', t('moderation.result.tempmute', 'TempMuteGuest', 'calm down'))
    await silent(mod, guest, 'too early', t('moderation.enforcement.muted-temp', 'calm down'))
    await sleep(5_000)
    const since = mod.now()
    guest.say('calm now')
    await mod.sees('calm now', { since })
  })

  scenario('a muted player cannot reach others through commands either, until unmuted', async () => {
    const mod = await server.join('WhisperMod', { op: true })
    // This is about the mute: six messages at once would be stopped as a flood.
    const guest = await server.join('WhisperGuest', { permissions: ['chat.protection.bypass'] })
    const commands = ['me', 'msg WhisperMod', 'tell WhisperMod', 'w WhisperMod', 'minecraft:msg WhisperMod', 'minecraft:me']
    await mod.run('/mute WhisperGuest insults', t('moderation.result.mute', 'WhisperGuest', 'insults'))
    for (const command of commands) {
      await silent(mod, guest, `still talking with ${command}`, t('moderation.enforcement.muted-permanent', 'insults'), `/${command}`)
    }
    // Everything else goes on working.
    await guest.run('/help', /help/i)
    await guest.run('/report WhisperMod muted for no reason', t('reports.filed', 'WhisperMod'))

    await mod.run('/unmute WhisperGuest', t('moderation.result.unmute', 'WhisperGuest', 1))
    for (const command of commands) {
      const since = mod.now()
      guest.say(`/${command} talking again with ${command}`)
      await mod.sees(`talking again with ${command}`, { since })
    }
  })

  scenario('a muted player cannot write on signs, in books and on items, until unmuted', async () => {
    const guest = await server.join('WritingGuest')
    await server.query('tp WritingGuest 20.5 -60 20.5')
    await until(() => Math.abs(guest.bot.entity.position.x - 20.5) < 1, { message: 'the guest to arrive' })
    await server.query('xp set WritingGuest 30 levels')
    const notice = t('moderation.enforcement.muted-permanent', 'insults')

    for (const muted of [true, false]) {
      if (muted) await server.command('mute WritingGuest insults', t('moderation.result.mute', 'WritingGuest', 'insults'))
      else await server.command('unmute WritingGuest', t('moderation.result.unmute', 'WritingGuest', 1))
      const since = guest.now()

      await server.query('setblock 21 -60 20 minecraft:air')
      await server.query('setblock 21 -60 20 minecraft:oak_sign')
      await guest.writeOnSign({ x: 21, y: -60, z: 20 }, 'text on a sign')
      const sign = async () => (await server.query('data get block 21 -60 20 front_text.messages')).includes('text on a sign')
      if (muted) await guest.sees(notice, { since })
      else await until(sign, { message: 'the text on the sign' })
      assert.equal(await sign(), !muted, 'the sign')

      await server.query('item replace entity WritingGuest hotbar.0 with minecraft:writable_book')
      guest.bot.setQuickBarSlot(0)
      guest.bot._client.write('edit_book', { hand: 0, pages: ['text in a book'], title: undefined })
      const book = async () => (await server.nbt('WritingGuest', 'Inventory')).includes('text in a book')
      if (!muted) await until(book, { message: 'the text in the book' })
      await server.tick()
      assert.equal(await book(), !muted, 'the book')

      const renamed = (await guest.renameInAnvil({ x: 20, y: -60, z: 22 }, 'text on an item')).includes('text on an item')
      assert.equal(renamed, !muted, 'the anvil')
      if (muted) assert.ok(guest.saw(notice, since, 'actionbar'), 'no notice at the anvil')
    }
  })

  scenario('a kick disconnects with the reason, and the player may come back', async () => {
    const mod = await server.join('KickMod', { op: true })
    const guest = await server.join('KickGuest')
    await mod.run('/kick KickGuest take a break', t('moderation.result.kick', 'KickGuest', 'take a break'))
    assert.match(await guest.kicked(), /take a break/)
    await server.join('KickGuest')
    await mod.run('/kick NobodyHere', t('command.error.player-not-found', 'NobodyHere'))
  })

  scenario('a temporary ban disconnects, refuses the player and is lifted by /unban', async () => {
    const mod = await server.join('BanMod', { op: true })
    const guest = await server.join('BanGuest')
    await mod.run('/ban BanGuest 7d griefing the spawn', t('moderation.result.tempban', 'BanGuest', 'griefing the spawn'))
    const screen = new RegExp(t('moderation.enforcement.banned-temp', 'griefing the spawn', /\d{4}-\d\d-\d\d \d\d:\d\d/).pattern)
    assert.match(await guest.kicked(), screen)
    assert.match((await server.tryJoin('BanGuest')).refused, screen)

    await mod.run('/unban BanGuest', t('moderation.result.unban', 'BanGuest', 1))
    await server.join('BanGuest')
    await mod.run('/unban BanGuest', t('moderation.action.not-banned'))
  })

  scenario('a short ban ends on its own', async () => {
    const guest = await server.join('ShortGuest')
    await server.command('ban ShortGuest 4s short', t('moderation.result.tempban', 'ShortGuest', 'short'))
    await guest.kicked()
    assert.ok((await server.tryJoin('ShortGuest')).refused, 'still banned')
    await sleep(4_000)
    await server.join('ShortGuest')
  })

  scenario('banning through the menus: form and question', async () => {
    const mod = await server.join('MenuBanMod', { op: true })
    const guest = await server.join('MenuBanGuest')
    await mod.open('/punish MenuBanGuest', t('moderation.gui.moderate.title', 'MenuBanGuest'))
    await mod.menu.click(t('moderation.gui.moderate.ban'))
    let form = await mod.asked(t('moderation.gui.form.ban.title', 'MenuBanGuest'))
    // What does not work is said in the form, and what was typed is still there.
    form.submit({ own_reason: 'menu reason', own_duration: 'two hours' })
    form = await mod.asked(t('moderation.gui.form.ban.title', 'MenuBanGuest'))
    assert.ok(form.body.some(line => appearsIn(t('moderation.gui.form.not-a-duration', 'two hours'), line)), form.body.join(' | '))
    form.submit({ own_duration: '2h' })
    await mod.menu.shown(t('moderation.gui.form.ban.question', 'MenuBanGuest'))
    assert.ok(mod.menu.texts.some(line => line.includes('menu reason')), String(mod.menu))
    const since = mod.now()
    await mod.menu.click(t('moderation.gui.form.ban.confirm', /2 hours/))
    await mod.sees(t('moderation.result.tempban', 'MenuBanGuest', 'menu reason'), { since })
    assert.match(await guest.kicked(), /menu reason/)

    // The same page lifts it again.
    await mod.menu.shown(t('moderation.gui.moderate.title', 'MenuBanGuest'))
    await mod.menu.open(t('moderation.gui.moderate.unban'), t('moderation.gui.moderate.unban-question', 'MenuBanGuest'))
    await mod.menu.click(t('moderation.gui.moderate.unban'))
    await mod.sees(t('moderation.result.unban', 'MenuBanGuest', 1), { since })
    await server.join('MenuBanGuest')
  })

  scenario('cancelling the form or the confirmation punishes nobody', async () => {
    const mod = await server.join('CancelMod', { op: true })
    const guest = await server.join('CancelGuest')
    const page = t('moderation.gui.moderate.title', 'CancelGuest')
    await mod.open('/punish CancelGuest', page)
    const form = t('moderation.gui.form.ban.title', 'CancelGuest')
    await mod.menu.click(t('moderation.gui.moderate.ban'))
    ;(await mod.asked(form)).cancel()
    await mod.menu.shown(page)
    await mod.menu.click(t('moderation.gui.moderate.ban'))
    ;(await mod.asked(form)).submit({ own_reason: 'changed my mind', own_duration: '1h' })
    await mod.menu.shown(t('moderation.gui.form.ban.question', 'CancelGuest'))
    await mod.menu.click(t('gui.cancel'))
    await mod.menu.shown(page)
    await mod.run('/history CancelGuest', t('commands.history.empty', 'CancelGuest'))
    assert.ok(guest.online)
  })

  scenario('a template goes one step further each time', async () => {
    const mod = await server.join('StepMod', { op: true })
    const guest = await server.join('StepGuest')
    const second = t('moderation.template.step.mute', '1 hour')
    await mod.run('/punish StepGuest spam', t('moderation.template.applied', 'Spam', 1, 4, t('moderation.result.warn', 'StepGuest', 'Spam')))

    // The menu knows about the first one and offers the second.
    await mod.open('/punish StepGuest', t('moderation.gui.moderate.title', 'StepGuest'))
    await mod.menu.open(t('moderation.gui.moderate.template'), t('moderation.gui.moderate.select-template', 'StepGuest'))
    const choice = await mod.menu.find('Spam')
    assert.match(choice.lore.join('\n'), new RegExp(t('moderation.gui.moderate.template-next', second, 2, 4).pattern))
    await mod.menu.open('Spam', t('moderation.gui.moderate.template-question', 'StepGuest'))
    let since = mod.now()
    await mod.menu.click(t('moderation.gui.moderate.template-confirm', second))
    await mod.sees(t('moderation.template.applied', 'Spam', 2, 4, t('moderation.result.tempmute', 'StepGuest', 'Spam', '1h')), { since })
    await silent(mod, guest, 'more spam', t('moderation.enforcement.muted-temp', 'Spam'))

    // Lifting the mute does not take the step back.
    await mod.run('/unmute StepGuest', t('moderation.result.unmute', 'StepGuest', 1))
    since = mod.now()
    await mod.run('/punish StepGuest spam', t('moderation.template.applied', 'Spam', 3, 4, t('moderation.result.tempmute', 'StepGuest', 'Spam', '1d')), { since })
  })

  scenario('the history lists every punishment, in the chat and in the menu', async () => {
    const mod = await server.join('HistoryMod', { op: true })
    const guest = await server.join('HistoryGuest')
    await mod.run('/warn HistoryGuest first', t('moderation.result.warn', 'HistoryGuest', 'first'))
    await mod.run('/mute HistoryGuest 1h second', t('moderation.result.tempmute', 'HistoryGuest', 'second'))
    await mod.run('/kick HistoryGuest third', t('moderation.result.kick', 'HistoryGuest', 'third'))
    await guest.kicked()

    let since = mod.now()
    await mod.run('/history HistoryGuest', t('commands.history.header', 'HistoryGuest', 3, 1, 1))
    for (const [type, reason] of [['warn', 'first'], ['temp-mute', 'second'], ['kick', 'third']]) {
      await mod.sees(t('commands.history.entry', ANY, t(`moderation.type.${type}`), reason, 'HistoryMod'), { since })
    }

    await mod.open('/punish HistoryGuest', t('moderation.gui.moderate.title', 'HistoryGuest'))
    await mod.menu.open(t('moderation.gui.moderate.history-count', 3), t('moderation.gui.list.title.all'))
    const reasons = mod.menu.items.flatMap(item => item.lore).filter(line => /first|second|third/.test(line))
    assert.equal(reasons.length, 3, String(mod.menu))

    // Lifting the mute from its detail page.
    const mute = mod.menu.items.find(item => item.lore.some(line => line.includes('second')))
    await mod.menu.clickSlot(mute.slot)
    await mod.menu.shown(t('moderation.gui.detail.title', 'HistoryGuest'))
    since = mod.now()
    await mod.menu.click(t('moderation.gui.moderate.unmute'))
    await mod.sees(t('moderation.result.unmute', 'HistoryGuest', 1), { since })
  })

  scenario('the list of punishments: what is in force, filter, search and every page', async () => {
    const mod = await server.join('ListMod', { op: true })
    await server.join('ListMuted')
    await mod.run('/mute ListMuted 1h shouting', t('moderation.result.tempmute', 'ListMuted', 'shouting'))
    await mod.run('/warn ListMuted swearing', t('moderation.result.warn', 'ListMuted', 'swearing'))
    // Everybody else in this file was punished before; with these the list has more than one page.
    for (let i = 1; i <= 40; i++) await server.command(`warn ListMuted number ${i}`, t('moderation.result.warn', 'ListMuted', `number ${i}`))

    await mod.open('/admin', t('gui.main-menu.title'))
    await mod.menu.open(t('menu.core.moderation.name'), t('moderation.gui.home.title'))
    await mod.menu.open(t('moderation.gui.home.active-count', ANY), t('moderation.gui.list.title.in-force'))
    // A warning holds nobody back: it is not among what is in force.
    const shown = () => mod.menu.items.filter(item => item.slot >= 9 && item.slot < 45)
    const says = text => shown().filter(item => item.lore.some(line => line.includes(text)))
    assert.equal(says('shouting').length, 1, String(mod.menu))
    assert.equal(says('number').length + says('swearing').length, 0, String(mod.menu))

    await mod.menu.open(t('gui.back'), t('moderation.gui.home.title'))
    await mod.menu.open(t('moderation.gui.home.recent-count', ANY), t('moderation.gui.list.title.all'))
    assert.equal(shown().length, 36, String(mod.menu))
    await mod.menu.click(t('gui.next-page'))
    await until(() => says('shouting').length === 1, { message: () => `the second page. ${mod.menu}` })

    await mod.menu.click(t('moderation.gui.list.search'))
    let form = await mod.asked()
    form.submit({ [form.inputs[0].key]: 'SWEAR' })
    await until(() => shown().length === 1 && says('swearing').length === 1, { message: () => `what was searched for. ${mod.menu}` })
    await mod.menu.click(t('moderation.gui.list.filter.clear'))
    await until(() => shown().length === 36, { message: () => `everything again. ${mod.menu}` })

    await mod.menu.open(t('moderation.gui.list.filter.open'), t('moderation.gui.list.filter.page-title'))
    await mod.menu.open(t('moderation.gui.list.filter.kind.mutes'), t('moderation.gui.list.title.mutes'))
    assert.ok(says('shouting').length === 1 && says('number').length === 0, String(mod.menu))
  })

  scenario('staff can only do what their permissions allow', async () => {
    const helper = await server.join('PermHelper', { permissions: ['menu.open', 'moderation.use', 'moderation.warn'] })
    const guest = await server.join('PermGuest')
    await helper.run('/admin ban PermGuest no right', t('error.no-permission'))
    await helper.run('/admin warn PermGuest allowed', t('moderation.result.warn', 'PermGuest', 'allowed'))
    await helper.open('/admin moderate PermGuest', t('moderation.gui.moderate.title', 'PermGuest'))
    assert.ok(helper.menu.item(t('moderation.gui.moderate.warn')))
    for (const button of ['kick', 'ban', 'ipban', 'mute', 'freeze', 'unban']) {
      assert.equal(helper.menu.item(t(`moderation.gui.moderate.${button}`)), undefined, button)
    }
    await guest.run('/admin warn PermHelper revenge', /./)
    await helper.run('/admin check PermGuest', t('error.no-permission'))
    assert.ok(guest.online)
  })

  // Last: everybody here plays from the same address.
  scenario('an IP ban disconnects and refuses every account from that address, but not who issued it', async () => {
    // Everybody here plays from the same address.
    const mod = await server.join('IpMod', { op: true })
    const guest = await server.join('IpGuest')
    const second = await server.join('IpSecond')
    await mod.run('/ipban IpGuest 1h evading', t('moderation.result.ipban-temp', 'IpGuest', 'evading'))
    assert.match(await guest.kicked(), /evading/)
    assert.match(await second.kicked(), /evading/)
    await server.tick()
    assert.ok(mod.online, 'the IP ban threw out who issued it')
    assert.match((await server.tryJoin('IpOther')).refused, /evading/)
    await mod.run('/checkban IpGuest', /evading/)
    await mod.run('/unban IpGuest', t('moderation.result.unban', 'IpGuest', 1))
    await server.join('IpOther')
  })
})

/** `guest` tries to say something, is told why not, and `listener` really does not hear it. */
async function silent (listener, guest, text, notice, command = '') {
  const since = { listener: listener.now(), guest: guest.now() }
  guest.say(`${command} ${text}`.trim())
  await until(() => guest.saw(notice, since.guest) || listener.saw(text, since.listener),
    { message: () => `${guest.name} to be told about the mute. Since then:\n${guest.transcript(since.guest)}` })
  // Whatever was said before this has arrived when the next message has.
  await listener.server.query('say all quiet')
  await listener.sees('all quiet', { since: since.listener })
  assert.ok(!listener.saw(text, since.listener), `"${text}" got through`)
  await guest.sees(notice, { since: since.guest })
}
