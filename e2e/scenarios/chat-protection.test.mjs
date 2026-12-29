import { release } from '../lib/downloads.mjs'
import { ANY, appearsIn, assert, sleep, suite, t, until } from '../lib/harness.mjs'

/** The last version without the chat protection. */
const OLD = '2.1.0'
const ADVERT = 'join play.example.fun now'
const NO_ADDRESSES = t('chat.protection.rule.advertising.blocked', ANY)
const SPOT = { x: 21, y: -60, z: 20 }

suite('chat-protection', ({ server, scenario }) => {
  scenario('an address is not sent, and the player is told why; ordinary sentences are', async () => {
    const listener = await server.join('AdListener')
    const writer = await server.join('AdWriter')
    await blocked(writer, listener, ADVERT, ADVERT, NO_ADDRESSES)
    await blocked(writer, listener, `/me says ${ADVERT}`, ADVERT, NO_ADDRESSES)
    await blocked(writer, listener, `/msg AdListener ${ADVERT}`, ADVERT, NO_ADDRESSES)
    const other = await server.join('AdWriter2')
    for (const [player, line] of [[writer, 'ok.dann bis gleich'], [other, '3.5 hearts left'], [other, 'this is 1.21.11'], [other, 'see modrinth.com for it']]) {
      await sent(player, listener, line, line)
    }
  })

  scenario('a word on the list becomes stars, also in disguise, until it is taken off the list', async () => {
    const admin = await server.join('WordAdmin', { op: true })
    const writer = await server.join('WordWriter')
    await admin.run('/admin filter add zonkhead', t('chat.protection.words.added', 'zonkhead'))
    await sent(writer, admin, 'what a zonkhead you are', /what a \*+ you are/)
    await sent(writer, admin, 'really a z0nkh3ad there', /really a \*+ there/)
    await sent(writer, admin, 'my zonkheadline is fine', 'my zonkheadline is fine')
    await admin.run('/admin filter remove zonkhead', t('chat.protection.words.removed', 'zonkhead'))
    await sent(writer, admin, 'no more zonkhead here', 'no more zonkhead here')
  })

  scenario('the same message goes through three times, "gg" as often as you like', async () => {
    const listener = await server.join('RepeatListener')
    const writer = await server.join('RepeatWriter')
    for (let i = 0; i < 3; i++) await sent(writer, listener, 'selling my old house', 'selling my old house')
    await blocked(writer, listener, 'selling my old house', 'selling my old house', t('chat.protection.rule.repeat.blocked'))
    const other = await server.join('RepeatWriter2')
    for (let i = 0; i < 5; i++) await sent(other, listener, 'gg', /RepeatWriter2.*gg/)
  })

  scenario('more than five messages in five seconds are too many', async () => {
    const listener = await server.join('FloodListener')
    const writer = await server.join('FloodWriter')
    const lines = ['hello there', 'anybody around', 'need some iron', 'where is spawn', 'nice weather today', 'bridge is broken']
    const since = { listener: listener.now(), writer: writer.now() }
    lines.forEach(line => writer.say(line))
    await writer.sees(t('chat.protection.rule.flood.blocked'), { since: since.writer })
    await everythingArrived(listener, since.listener)
    assert.deepEqual(lines.filter(line => listener.saw(line, since.listener)), lines.slice(0, 5))
  })

  scenario('shouting is sent in lower case, stretched letters are cut', async () => {
    const listener = await server.join('LoudListener')
    const writer = await server.join('LoudWriter')
    await sent(writer, listener, 'GIVE ME THE DIAMONDS', /Give me the diamonds/)
    await sent(writer, listener, 'nooooooooooooo way', /\bno{5} way/)
  })

  scenario('on signs, in books and on items no addresses either - but capital letters', async () => {
    const writer = await server.join('ThingWriter')
    await server.query(`tp ThingWriter ${SPOT.x - 0.5} ${SPOT.y} ${SPOT.z + 0.5}`)
    await until(() => Math.abs(writer.bot.entity.position.x - SPOT.x + 0.5) < 1, { message: 'the writer to arrive' })
    await server.query('xp set ThingWriter 30 levels')

    const sign = async text => {
      await server.query(`setblock ${SPOT.x} ${SPOT.y} ${SPOT.z} minecraft:air`)
      await server.query(`setblock ${SPOT.x} ${SPOT.y} ${SPOT.z} minecraft:oak_sign`)
      await writer.writeOnSign(SPOT, text)
      return () => server.query(`data get block ${SPOT.x} ${SPOT.y} ${SPOT.z} front_text.messages`)
    }
    const book = async text => {
      await server.query('item replace entity ThingWriter hotbar.0 with minecraft:writable_book')
      writer.bot.setQuickBarSlot(0)
      writer.bot._client.write('edit_book', { hand: 0, pages: [text], title: undefined })
      return () => server.nbt('ThingWriter', 'Inventory')
    }
    const item = async text => {
      const inventory = await writer.renameInAnvil({ x: SPOT.x - 1, y: SPOT.y, z: SPOT.z + 2 }, text)
      return async () => inventory
    }
    for (const [what, write] of Object.entries({ sign, book, item })) {
      const loud = await write('THE BIG SHOP')
      await until(async () => (await loud()).includes('THE BIG SHOP'), { message: `the text on the ${what}` })
      // The game disconnects who edits books faster than once a second.
      if (what === 'book') await sleep(1_100)
      const since = writer.now()
      const read = await write('play.example.fun')
      await writer.sees(NO_ADDRESSES, { since })
      await server.tick()
      assert.ok(!(await read()).includes('example.fun'), `the address is on the ${what}`)
    }
  })

  scenario('staff who may are told, with the original text; others are not', async () => {
    const staff = await server.join('NoticeStaff', { permissions: ['chat.protection.notify'] })
    const guest = await server.join('NoticeGuest')
    const writer = await server.join('NoticeWriter')
    const since = { staff: staff.now(), guest: guest.now() }
    await blocked(writer, guest, ADVERT, ADVERT, NO_ADDRESSES)
    const notice = await staff.sees(ADVERT, { since: since.staff })
    for (const part of ['NoticeWriter', t('chat.protection.rule.advertising.name')]) assert.ok(appearsIn(part, notice), notice)
    assert.ok(!guest.saw('NoticeWriter', since.guest), guest.transcript(since.guest))
  })

  scenario('the permission to bypass counts for all rules, or for the one it names', async () => {
    const listener = await server.join('BypassListener')
    const trusted = await server.join('BypassAll', { permissions: ['chat.protection.bypass'] })
    const partner = await server.join('BypassOne', { permissions: ['chat.protection.bypass.advertising'] })
    await sent(trusted, listener, `COME AND ${ADVERT}`, `COME AND ${ADVERT}`)
    await sent(trusted, listener, 'THIS IS VERY LOUD', 'THIS IS VERY LOUD')
    await sent(partner, listener, ADVERT, ADVERT)
    await sent(partner, listener, 'THIS IS VERY LOUD', /This is very loud/)
  })
})

suite('chat-protection-punish', {
  config: {
    'chat.protection.advertising.punish.after': 2,
    'chat.protection.advertising.punish.within': '10m',
    'chat.protection.advertising.punish.template': 'advertising'
  }
}, ({ server, scenario }) => {
  scenario('after so many violations the template punishes, in the name of the chat protection', async () => {
    const admin = await server.join('PunishAdmin', { op: true })
    const writer = await server.join('PunishWriter')
    await blocked(writer, admin, ADVERT, undefined, NO_ADDRESSES)
    await sent(writer, admin, 'still able to talk', 'still able to talk')
    await blocked(writer, admin, 'come to mc.example.fun instead', undefined, NO_ADDRESSES)
    // The first step of the template is a mute for a day.
    const muted = t('moderation.enforcement.muted-temp', /Advertising other servers.*/, ANY)
    await until(async () => {
      const since = writer.now()
      writer.say('can anybody hear me')
      await server.tick()
      return writer.saw(muted, since)
    }, { message: () => `the mute. ${writer.transcript(0)}` })
    await admin.run('/history PunishWriter', t('chat.protection.issuer'))
  })
})

suite('chat-protection-update', { start: false, existing: true }, ({ server, scenario }) => {
  scenario(`a server updated from ${OLD} keeps its chat as it was, until somebody switches the protection on`, async () => {
    server.install(await release(OLD))
    await server.start()
    await server.stop()
    // The log of the old version is not what is tested.
    server.takeProblems()
    server.install(process.env.E2E_PLUGIN_JAR)
    let since = server.log.length
    await server.start()
    await server.logged(/chat protection.*switched OFF/, { since })
    assert.equal(server.config('chat.protection.enabled'), false)

    const listener = await server.join('UpdateListener')
    const writer = await server.join('UpdateWriter')
    await sent(writer, listener, ADVERT, ADVERT)
    await server.command('admin filter on', t('chat.protection.switched-on'))
    await blocked(writer, listener, `please ${ADVERT}`, `please ${ADVERT}`, NO_ADDRESSES)

    since = server.log.length
    await server.restart()
    assert.equal(server.config('chat.protection.enabled'), true)
    assert.ok(!server.log.slice(since).some(({ text }) => /switched OFF/.test(text)), 'said a second time')
  })
})

suite('chat-protection-new-server', { config: null }, ({ server, scenario }) => {
  // The defaults include statistics and update checks. They get nowhere (see Server#start) and may say so once.
  server.allowError(/Could not send anonymous usage statistics|Could not check/)

  scenario('on a new server the protection is on', async () => {
    assert.equal(server.config('chat.protection.enabled'), true)
    const listener = await server.join('NewListener')
    const writer = await server.join('NewWriter')
    await blocked(writer, listener, ADVERT, ADVERT, NO_ADDRESSES)
    await sent(writer, listener, 'hello everybody', 'hello everybody')
  })
})

/** `writer` says `line`, and `listener` hears `expected`. */
async function sent (writer, listener, line, expected) {
  const since = { listener: listener.now(), writer: writer.now() }
  writer.say(line)
  await until(() => listener.saw(expected, since.listener), {
    message: () => `${listener.name} to hear "${expected}".\n${listener.transcript(since.listener)}\n${writer.name} saw:\n${writer.transcript(since.writer)}`
  })
}

/** `writer` says `line` and is told `why` it was not sent; nothing with `unheard` in it reaches `listener`. */
async function blocked (writer, listener, line, unheard, why) {
  const since = { listener: listener.now(), writer: writer.now() }
  writer.say(line)
  await writer.sees(why, { since: since.writer })
  await everythingArrived(listener, since.listener)
  if (unheard) assert.ok(!listener.saw(unheard, since.listener), `it was sent: ${listener.transcript(since.listener)}`)
}

/** Whatever was said before this has arrived when the next message has. */
async function everythingArrived (listener, since) {
  await listener.server.query('say all quiet')
  await listener.sees('all quiet', { since })
}
