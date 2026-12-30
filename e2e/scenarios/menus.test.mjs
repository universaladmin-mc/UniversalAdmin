import { MINECRAFT_VERSION } from '../lib/config.mjs'
import { ANY, appearsIn, assert, de, equals, foreignTo, sleep, stays, suite, t, until } from '../lib/harness.mjs'

const MODULES = ['players', 'moderation', 'backups', 'reports', 'chat', 'nick', 'server', 'worlds', 'whitelist', 'performance', 'audit-log', 'schedule', 'alerts', 'settings']
const TITLES = {
  players: 'players.gui.home.title',
  moderation: 'moderation.gui.home.title',
  backups: 'backups.gui.list.title',
  reports: 'reports.gui.list.title',
  chat: 'chat.gui.title',
  nick: 'nick.gui.title',
  server: 'server.gui.home.title',
  worlds: 'worlds.gui.home.title',
  whitelist: 'whitelist.gui.home.title',
  performance: 'performance.gui.home.title',
  'audit-log': 'audit.gui.title',
  schedule: 'schedule.gui.title',
  alerts: 'alerts.gui.title',
  settings: 'settings.gui.home.title'
}

suite('menus', ({ server, scenario }) => {
  scenario('every module page opens from the main menu, and back leads there again', async () => {
    const admin = await server.join('MenuAdmin', { op: true })
    const main = await admin.open('/admin', t('gui.main-menu.title'))
    for (const module of MODULES) {
      await main.open(t(`menu.core.${module}.name`), t(TITLES[module]))
      assertClean(`the page "${admin.menu.title}"`, admin.menu.texts)
      await main.open(t('gui.back'), t('gui.main-menu.title'))
    }
    // The ranks are one click further, behind what the rights of the staff have to do with.
    await main.open(t('team.help.button'), t('team.help.title'))
    await main.open(t('team.help.ranks'), t('ranks.gui.title'))
    assertClean(`the page "${admin.menu.title}"`, admin.menu.texts)
  })

  scenario('heads in an open menu do not ask Mojang for their skins again and again', async () => {
    const admin = await server.join('HeadAdmin', { op: true })
    await server.join('HeadGuest')
    const since = server.log.length
    const asked = () => server.log.slice(since).filter(({ text }) => text.startsWith("Couldn't look up profile properties")).length
    await admin.open('/admin', t('gui.main-menu.title'))
    // It draws itself again every second.
    await stays(() => asked() === 0, { duration: 3_000, message: 'nobody to be looked up for the main menu' })
    await admin.menu.open(t('menu.core.players.name'), t('players.gui.home.title'))
    await stays(() => asked() === 0, { duration: 1_000, message: 'nobody to be looked up for the list of players' })
  })

  scenario('the main menu only offers what somebody may use', async () => {
    const helper = await server.join('MenuHelper', { permissions: ['menu.open', 'reports.view'] })
    const guest = await server.join('MenuGuest')
    const menu = await helper.open('/admin', t('gui.main-menu.title'))
    assert.ok(menu.item(t('menu.core.reports.name')))
    assert.ok(menu.item(t('menu.core.alerts.name')), 'everybody on the team chooses their own alerts')
    for (const module of MODULES.filter(name => name !== 'reports' && name !== 'alerts')) {
      assert.equal(menu.item(t(`menu.core.${module}.name`)), undefined, module)
    }
    await guest.run('/admin', /./)
    assert.ok(!guest.menu.isOpen)
  })

  scenario('one permission is enough for the page it belongs to, and the page shows only that part', async () => {
    const parts = [
      ['chat.protection.violations', 'chat', ['chat.protection.gui.violations']],
      ['chat.protection.view', 'chat', ['chat.gui.protection']],
      ['chat.staff', 'chat', ['chat.gui.staffchat']],
      ['chat.manage', 'chat', ['chat.gui.open', 'chat.gui.slowmode', 'chat.gui.clear']],
      ['server.broadcast', 'server', ['server.gui.home.row.broadcast', 'server.gui.home.broadcast-message',
        'server.gui.home.broadcast-title', 'server.gui.home.broadcast-actionbar']],
      ['server.maintenance', 'server', ['server.gui.home.row.maintenance', 'server.gui.maintenance.switch']],
      ['server.restart', 'server', ['server.gui.home.row.lifecycle', 'server.gui.home.restart', 'server.gui.home.cancel']],
      ['doctor', 'server', ['server.gui.home.doctor']],
      ['whitelist.add', 'whitelist', ['whitelist.gui.row.server', 'whitelist.gui.home.add']],
      ['nick.see', 'nick', ['nick.gui.none-active']]
    ]
    const helper = await server.join('MenuParts', { permissions: ['menu.open'] })
    for (const [permission, module, expected] of parts) {
      await server.permission('MenuParts', permission, true)
      await helper.open('/admin', t('gui.main-menu.title'))
      const offered = MODULES.filter(name => helper.menu.item(t(`menu.core.${name}.name`)))
      // Everybody who may open the menu chooses their own alerts.
      assert.deepEqual(offered, [module, 'alerts'], permission)
      await helper.menu.open(t(`menu.core.${module}.name`), t(TITLES[module]))
      const shown = helper.menu.items.filter(item => item.slot >= 9).map(item => item.name)
      assert.equal(shown.length, expected.length, `${permission}: ${shown}`)
      for (const key of expected) {
        assert.ok(shown.some(name => appearsIn(t(key), name)), `${permission}: ${key} in ${shown}`)
      }
      if (permission === 'chat.protection.violations') {
        await helper.menu.open(t('chat.protection.gui.violations'), t('chat.protection.gui.violations-title'))
      }
      await server.permission('MenuParts', permission, false)
    }
  })

  scenario('a page that has nothing for somebody says so instead of being empty', async () => {
    await server.join('NothingGuest')
    const helper = await server.join('NothingHelper', { permissions: ['menu.open', 'players.view', 'moderation.use'] })
    const { menu } = helper
    await helper.open('/admin player NothingGuest', 'NothingGuest')
    await menu.open(t('players.gui.profile.actions'), t('players.gui.actions.title', 'NothingGuest'))
    await menu.find(t('gui.nothing-allowed'))
    assert.deepEqual(menu.items.filter(item => item.slot >= 9).map(item => item.name).length, 1, String(menu))

    // With players.view there would be the way to the profile.
    await server.permission('NothingHelper', 'players.view', false)
    await helper.open('/admin moderate NothingGuest', t('moderation.gui.moderate.title', 'NothingGuest'))
    await menu.find(t('gui.nothing-allowed'))

    // Something is in force, but it is not theirs to lift.
    await server.permission('NothingHelper', 'moderation.unban', true)
    await server.command('mute NothingGuest shouting', t('moderation.result.mute', 'NothingGuest', 'shouting'))
    await helper.open('/admin moderate NothingGuest', t('moderation.gui.moderate.title', 'NothingGuest'))
    await menu.find(t('moderation.gui.moderate.nothing-to-lift'))
    await server.permission('NothingHelper', 'moderation.unmute', true)
    await menu.click(t('gui.refresh'))
    await menu.gone(t('moderation.gui.moderate.nothing-to-lift'))
    await server.command('unmute NothingGuest', t('moderation.result.unmute', 'NothingGuest', 1))
  })

  async function openWorld (player) {
    await player.open('/admin', t('gui.main-menu.title'))
    await player.menu.open(t('menu.core.worlds.name'), t('worlds.gui.home.title'))
    await player.menu.open(/^world$/, /^world$/)
  }

  async function openChest (player) {
    const { x, y, z } = player.bot.entity.position.floored().offset(1, 0, 0)
    await server.query(`setblock ${x} ${y} ${z} minecraft:chest`)
    const chest = await until(() => {
      const found = player.bot.blockAt(player.bot.entity.position.clone().set(x, y, z))
      return found?.name === 'chest' && found
    }, { message: 'the chest' })
    await player.bot.activateBlock(chest)
    await until(() => player.menu.isOpen && player.menu.filled, { message: 'the chest to open' })
  }

  /** A button is only done when its entry in the audit log is written: until `during` is over, none is. */
  async function withSlowDatabase (during) {
    const lock = server.lockDatabase()
    try {
      await during()
    } finally {
      lock.release()
    }
  }

  /** Runs `step` and waits for the answer `done`, which a slow database holds back until `step` is over. */
  async function slowly (player, done, step) {
    const since = player.now()
    await withSlowDatabase(async () => {
      await step()
      await server.tick()
      assert.ok(!player.saw(done, since), `"${done}" already`)
    })
    await player.sees(done, { since })
  }

  scenario.knownBug('a page left while its button is still working does not come back',
    'pages reopen themselves when an action is done, without checking whether they are still open', async () => {
      const admin = await server.join('LeftThePage', { op: true })
      const main = t('gui.main-menu.title')
      const openMain = () => admin.open('/admin', main)
      const setSpawn = async () => {
        await admin.menu.open(t('worlds.gui.buttons.set-spawn'), t('worlds.gui.spawn.title', 'world'))
        await admin.menu.click(t('worlds.gui.spawn.confirm'))
      }
      const setTime = async () => {
        await admin.menu.click(CLOCK)
        ;(await admin.asked(t('worlds.gui.buttons.set-time'))).submit({ own: '6000' })
      }
      const SPAWN_SET = t('worlds.result.spawn-set', ANY, ANY)
      const ways = [
        ['the menu closed', setSpawn, () => admin.menu.close(), SPAWN_SET],
        ['the main menu opened', setSpawn, openMain, SPAWN_SET],
        ['a chest opened', setSpawn, async () => { await admin.menu.close(); await openChest(admin) }, SPAWN_SET],
        ['the main menu opened after a form', setTime, openMain, t('worlds.result.time-set', ANY, ANY, ANY)]
      ]
      const back = []
      for (const [way, click, leave, done] of ways) {
        await openWorld(admin)
        const since = admin.now()
        let left
        await withSlowDatabase(async () => {
          await click()
          await server.tick()
          await leave()
          left = admin.menu.title
          assert.notEqual(left, 'world', way)
          assert.ok(!admin.saw(done, since), `${way}: done before the page was left`)
        })
        await admin.sees(done, { since })
        await sleep(1_500)
        if (admin.menu.title !== left) back.push(`${way}: "${admin.menu.title}" instead of "${left}"`)
      }
      assert.deepEqual(back, [], 'the page opened again by itself')
    }, { fixedIn: '2.2.0' })

  scenario('a page left while it still asks the database does not come back', async () => {
    const admin = await server.join('LeftTheQuestion', { op: true })
    await server.join('AskedAbout')
    const ways = {
      'choosing a template': async () => {
        await admin.open('/punish AskedAbout', t('moderation.gui.moderate.title', 'AskedAbout'))
        return () => admin.menu.click(t('moderation.gui.moderate.template'))
      },
      'looking for a player in the audit log': async () => {
        await admin.open('/admin', t('gui.main-menu.title'))
        await admin.menu.open(t('menu.core.audit-log.name'), t('audit.gui.title'))
        await admin.menu.open(t('audit.gui.filter.open'), t('audit.gui.filter.page-title'))
        return async () => {
          await admin.menu.click(t('audit.gui.filter.who-all'))
          ;(await admin.asked(t('audit.gui.filter.who-title'))).submit({ value: 'NobodyKnowsMe' })
        }
      }
    }
    const back = []
    for (const [way, prepare] of Object.entries(ways)) {
      const ask = await prepare()
      await withSlowDatabase(async () => {
        // Reading waits behind something that wants to write.
        server.console('warn AskedAbout keeps the database busy')
        await server.tick()
        await ask()
        await server.tick()
        if (admin.menu.isOpen) await admin.menu.close()
        assert.ok(!admin.menu.isOpen, way)
      })
      await sleep(3_000)
      if (admin.menu.isOpen) back.push(`${way}: "${admin.menu.title}"`)
    }
    assert.deepEqual(back, [], 'a page opened by itself')
  })

  scenario('after a form, a choice or a confirmation the page is there again', async () => {
    const admin = await server.join('BackOnPage', { op: true })
    const forward = (done, step) => slowly(admin, done, step)

    await openWorld(admin)
    await forward(t('worlds.result.time-set', ANY, ANY, ANY), async () => {
      await admin.menu.click(CLOCK)
      ;(await admin.asked(t('worlds.gui.buttons.set-time'))).submit({ own: '6000' })
    })
    await admin.menu.shown(/^world$/)

    await forward(t('worlds.result.weather-set', ANY, ANY), async () => {
      await admin.menu.click(new RegExp(`^${t('worlds.gui.field.weather').pattern}: `))
      await admin.menu.shown(t('worlds.gui.buttons.set-weather'))
      await admin.menu.click(t('worlds.gui.weather.rain'))
    })
    await admin.menu.shown(/^world$/)
    await admin.menu.find(new RegExp(`: ${t('worlds.gui.weather.rain').pattern}`))

    // Cancelling is not an action and leads back at once.
    await admin.menu.click(CLOCK)
    ;(await admin.asked(t('worlds.gui.buttons.set-time'))).cancel()
    await admin.menu.shown(/^world$/)

    await server.query('summon minecraft:pig 5 -60 5')
    await admin.open('/admin', t('gui.main-menu.title'))
    await admin.menu.open(t('menu.core.performance.name'), t('performance.gui.home.title'))
    await admin.menu.open(t('performance.gui.home.entities-nav'), t('performance.gui.entities.title'))
    await forward(t('performance.result.entities-cleared', ANY, ANY, ANY), async () => {
      await admin.menu.open(t('performance.gui.entities.group.all.name', ANY), t('performance.gui.entities.group.all.ask', ANY))
      // The question begins with the same word as the button, and goes on after the number.
      await admin.menu.click(t('performance.gui.entities.clear-confirm', ANY), { where: item => /\d$/.test(item.name) })
    })
    await admin.menu.shown(t('performance.gui.entities.title'))
  })

  scenario('below an icon there is our text only, whatever item it is', async () => {
    const lines = await gameLines(server, 'icons')
    // Nothing hides the lines of these two, so they are no icons for a menu.
    const known = /^(\w+_SMITHING_TEMPLATE|DISC_FRAGMENT_5): /
    assert.ok(lines.some(line => known.test(line)), `the check itself finds nothing any more: ${lines}`)
    assert.deepEqual(lines.filter(line => !known.test(line)), [])
  })

  scenario('the profile of a player and the actions behind it say below every button what it does', async () => {
    const admin = await server.join('ToldAdmin', { op: true })
    await server.join('ToldGuest')
    // Two buttons with one picture are told apart by reading only. Heads differ by whose they are.
    const pictures = () => admin.menu.items.filter(({ name, type }) => name && type !== 'player_head' && !type.endsWith('_stained_glass_pane'))
      .map(({ type }) => type)
    const twice = () => pictures().filter((type, index, all) => all.indexOf(type) !== index)
    await admin.open('/punish ToldGuest', t('moderation.gui.moderate.title', 'ToldGuest'))
    assert.deepEqual(twice(), [])
    await admin.menu.open(t('moderation.gui.moderate.profile', 'ToldGuest'), /^ToldGuest$/)
    // The numbers are looked up after the page is drawn, and bring an item of their own.
    await admin.menu.find(t('moderation.gui.moderate.history-count', 0))
    const everywhere = ['gui.back', 'gui.home', 'gui.close', 'gui.refresh'].map(key => t(key))
    // In slot 4 is whose profile this is.
    const silent = () => admin.menu.items.filter(({ slot, name, lore, type }) =>
      slot !== 4 && name && lore.length === 0 && !type.endsWith('_stained_glass_pane') && !everywhere.some(text => equals(text, name)))
    assert.deepEqual(silent().map(item => item.name), [])
    assert.deepEqual(twice(), [])
    const where = await admin.menu.find(t('players.gui.profile.info.where', 'world'))
    assert.ok(!where.lore.some(line => line.startsWith(`${t('players.gui.field.world')}:`)), `the world twice: ${where.lore.join(' | ')}`)
    await admin.menu.open(t('players.gui.profile.actions'), t('players.gui.actions.title', 'ToldGuest'))
    assert.deepEqual(silent().map(item => item.name), [])
  })

  scenario('an extension whose button throws does not take the profile away, and is in the log once', async () => {
    const admin = await server.join('BrokenAdmin', { op: true })
    await server.join('BrokenGuest')
    // Both places for extensions on a profile are taken by one that throws, the third is not there at all.
    for (const part of ['visible', 'icon', 'click']) assert.equal(await server.query(`e2e broken ${part}`), '')
    try {
      for (let round = 0; round < 2; round++) {
        await admin.open('/punish BrokenGuest', t('moderation.gui.moderate.title', 'BrokenGuest'))
        await admin.menu.open(t('moderation.gui.moderate.profile', 'BrokenGuest'), /^BrokenGuest$/)
        for (const kind of ['kick', 'ban', 'freeze']) await admin.menu.find(t(`moderation.gui.moderate.${kind}`))
        await admin.menu.find(t('gui.broken.name'))
        assert.equal(admin.menu.item('Broken visible'), undefined)
      }
      const clicked = admin.now()
      await admin.menu.click('Broken click')
      await admin.sees(t('gui.broken.click'), { since: clicked })
    } finally {
      for (const part of ['visible', 'icon', 'click']) await server.query(`e2e broken ${part} off`)
    }
    // Only now: a command's answer comes after everything that was logged before it.
    const logged = server.takeProblems()
    for (const part of ['visible', 'icon', 'click']) {
      assert.equal(logged.filter(text => text.includes(`Profile button e2e:broken-${part} failed`)).length, 1, `the warning about "${part}"`)
    }
    assert.equal(logged.length, 3, logged.join('\n'))
  })

  scenario('with twelve extensions nothing is missing from the main menu and the settings', async () => {
    const admin = await server.join('ManyAdmin', { op: true })
    assert.equal(await server.query('e2e extensions 12'), '')
    try {
      const { menu } = admin
      const rest = async title => {
        const seen = menu.names.filter(name => name.startsWith('Extra '))
        await menu.open(t('gui.more-buttons', ANY), title)
        return [...seen, ...menu.names.filter(name => name.startsWith('Extra '))]
      }
      const twelve = Array.from({ length: 12 }, (_, i) => `Extra ${i + 1}`).sort()

      await admin.open('/admin', t('gui.main-menu.title'))
      // The last group still has its row, with the way to the settings.
      for (const name of [t('menu.core.server.name'), t('menu.core.settings.name'), t('gui.help.button')]) await menu.find(name)
      assert.deepEqual((await rest(t('gui.main-menu.group.players'))).sort(), twelve)
      await menu.open('Extra 12', t('team.help.title'))
      await menu.open(t('gui.back'), t('gui.main-menu.group.players'))
      await menu.open(t('gui.back'), t('gui.main-menu.title'))

      await menu.open(t('menu.core.settings.name'), t('settings.gui.home.title'))
      assert.deepEqual((await rest(t('settings.gui.home.group.extensions'))).sort(), twelve)
      await menu.open('Extra 12', t('settings.gui.section.title', 'Extra 12'))
    } finally {
      await server.restart()
    }
  })

  // Later versions leave a menu open when its player is teleported: there this would prove nothing.
  if (MINECRAFT_VERSION === '1.21.7') {
    scenario('a teleport closes the menu, and afterwards the page is there again', async () => {
      const admin = await server.join('Teleported', { op: true })
      await server.query('tp Teleported 60.5 -60 60.5')
      await until(() => Math.abs(admin.bot.entity.position.x - 60.5) < 1, { message: 'the teleport away' })
      await openWorld(admin)
      await slowly(admin, t('worlds.result.teleported-spawn', ANY, ANY), async () => {
        await admin.menu.click(t('worlds.gui.buttons.teleport'))
        await until(() => !admin.menu.isOpen, { message: 'the teleport to close the menu' })
      })
      await admin.menu.shown(/^world$/)
      assert.ok(Math.abs(admin.bot.entity.position.x - 60.5) > 10, 'still at the old place')
    })
  }

  // The page with the updates opens like any other, and says that GitHub cannot be reached from here.
  server.allowError(/Could not check UniversalAdmin for updates/)

  scenario('every page and form behind the menus opens without an error', async () => {
    await fill(server, 'en')
    const crawler = new Crawler(await server.join('Crawl_en', { op: true }), t)
    await crawler.run()
    crawler.report()
    assert.ok(crawler.pages.size > 40, `only ${crawler.pages.size} pages: ${[...crawler.pages].join(', ')}`)
    assert.ok(crawler.forms.size > 12, `only ${crawler.forms.size} forms: ${[...crawler.forms].join(', ')}`)
    // It clicks more than 300 times: two to four minutes, and more with every new page.
  }, { times: 3 })

  scenario('a German game gets German pages only, on a server that speaks English', async () => {
    await fill(server, 'de')
    const crawler = new Crawler(await server.join('Crawl_de', { op: true, language: 'de_de' }), de,
      { depth: 2, foreign: foreignTo('de_DE', 'en_US') })
    await crawler.run()
    crawler.report()
    assert.ok(crawler.pages.size > 25, `only ${crawler.pages.size} pages: ${[...crawler.pages].join(', ')}`)
  }, { times: 2 })
})

/** The tooltips in which the game says something below our text, "MATERIAL: line | line" - see the helper plugin. */
async function gameLines (server, command) {
  // The server may be logging something else at the same time, such as a skin it cannot look up.
  return (await server.query(`e2e ${command}`)).split('\n').filter(line => /^[A-Z][A-Z0-9_]*: .* \| /.test(line))
}

/** The time on the page of a world, e.g. "Time: 12:00". */
const CLOCK = new RegExp(`^${t('worlds.gui.field.time').pattern}: `)

/** Something to show on every list: players online and offline, punishments, reports, notes, whitelist entries. */
async function fill (server, suffix) {
  // An earlier crawl switched on what it could.
  await server.query('admin whitelist off')
  await server.query('admin chat unlock')
  await server.query('difficulty peaceful')
  const name = `Seed_${suffix}`
  const seed = await server.join(name)
  const other = await server.join(`Other_${suffix}`)
  await other.run(`/report ${name} griefing my house`, t('reports.filed', name))
  await server.command(`admin notes ${name} add keeps coming back`, t('moderation.notes.added', name))
  await server.command(`admin whitelist add ${name}`, t('whitelist.result.added', name))
  await server.command(`warn ${name} warned`, t('moderation.result.warn', name))
  await server.command(`mute ${name} 1h muted`, t('moderation.result.tempmute', name))
  await server.command(`ban Other_${suffix} 1h banned`, t('moderation.result.tempban', `Other_${suffix}`))
  await other.kicked()
  await seed.sees(/./, { since: 0 })
}

/** The one text that shows markup on purpose: it explains how to write it. */
const EXPLAINS_MARKUP = [t, de].map(texts => texts('server.task.announcement.hint'))

/** Nothing on a page or form may show a missing text, an unfilled placeholder, raw markup or another language. */
function assertClean (where, texts, foreign = () => false) {
  for (const text of texts) {
    if (!EXPLAINS_MARKUP.some(hint => equals(hint, text))) {
      assert.doesNotMatch(text, /\[missing: |\{\d+\}|<\/?(?:red|green|gray|white|gold|aqua|yellow|bold)>|\bnull\b/, `on ${where}`)
    }
    assert.ok(!foreign(text), `another language on ${where}: ${text}`)
  }
}

/**
 * Clicks its way through everything that can be reached from the main menu. It never confirms anything, and leaves out
 * what cannot be undone by the next click or would end the crawl.
 */
class Crawler {
  constructor (player, texts, { depth = 5, foreign } = {}) {
    this.player = player
    this.depth = depth
    this.foreign = foreign
    this.t = texts
    this.pages = new Set()
    this.forms = new Set()
    this.clicks = 0
    this.never = [
      'gui.close', 'gui.back', 'gui.home', 'gui.refresh', 'gui.loading', 'gui.confirm', 'gui.cancel',
      'gui.next-page', 'gui.previous-page', 'gui.page-indicator',
      // Takes the own inventory (and with it the way back) or moves the crawler away from the menu.
      'moderation.gui.home.staffmode'
    ].map(key => texts(key))
    this.never.push(texts('gui.main-menu.toggle-off', texts('moderation.toggle.staff-mode')))
    // The world stays peaceful: a monster that kills the crawler closes the menu.
    this.never.push(/^options\.difficulty\.(easy|normal|hard)$/)
  }

  get menu () { return this.player.menu }

  async run () {
    try {
      await this.#home()
      await this.#visit([])
    } catch (error) {
      error.message = `${error.message}\n  The last click was on ${this.last ?? 'nothing yet'}.`
      throw error
    }
  }

  report () {
    console.log(`${this.player.name}: ${this.clicks} clicks, ${this.pages.size} kinds of pages, ${this.forms.size} kinds of forms`)
    if (process.env.E2E_VERBOSE) console.log(`  Pages: ${[...this.pages].join(', ')}\n  Forms: ${[...this.forms].join(', ')}`)
  }

  async #home () { await this.player.open('/admin', this.t('gui.main-menu.title')) }

  /** Everything worth a click on the page that is open now, then on to what it leads to. */
  async #visit (path) {
    assertClean(`the page "${this.menu.title}"`, this.menu.texts, this.foreign)
    assert.deepEqual(await gameLines(this.player.server, `tooltips ${this.player.name}`), [],
      `lines of the game in a tooltip on the page "${this.menu.title}"`)
    const kind = this.#page
    this.pages.add(kind)
    if (path.length >= this.depth) return
    for (const name of this.#candidates()) {
      if (!await this.#goTo(path, kind)) return
      await this.#click(name, path, kind)
    }
  }

  /** A page is the same kind for every player, report or world. */
  #kind (title) {
    return title.replace(/(?:Seed|Other|Crawl)_\w+/g, '*').replace(/MenuAdmin|MenuHelper|MenuGuest/g, '*').replace(/#\d+/g, '#').replace(/world\w*/, 'world')
  }

  /** The page that is open. The settings of the chat are not the page of the chat, although both are called that. */
  get #page () { return this.#kind(this.menu.title) + (this.#showsSettings ? ' (settings)' : '') }

  /** Every setting ends with where it is in config.yml. */
  get #showsSettings () { return this.menu.items.some(item => /^[a-z-]+(\.[a-z0-9-]+)+$/.test(item.lore.at(-1) ?? '')) }

  #candidates () {
    // A question: the button beside "cancel" is named after what it does.
    if (this.menu.item(this.t('gui.cancel'))) return []
    const items = this.menu.items.filter(item => item.slot !== 4 && !this.never.some(text => appearsIn(text, item.name)))
    // Settings have a test of their own; changing all of them here would change what the crawl sees.
    if (this.#showsSettings) return items.slice(0, 1).map(item => item.name)
    // One or two entries stand for a whole list.
    const list = this.menu.item(this.t('gui.page-indicator'))
    let entries = 0
    return items.filter(item => !list || item.slot >= 45 || item.slot < 9 || ++entries <= 2).map(item => item.name)
  }

  /** Back to the page at the end of `path`, from wherever the last click led. */
  async #goTo (path, kind) {
    this.player.form?.cancel()
    if (this.menu.isOpen && this.#page === kind) return true
    await this.#home()
    for (const step of path) {
      const item = this.menu.item(step)
      // Gone since: a report somebody handled, a switch that now says "on".
      if (!item) return false
      const before = this.menu.title
      await this.menu.clickSlot(item.slot)
      await until(() => this.menu.isOpen && this.menu.filled && this.menu.title !== before && !this.menu.item(this.t('gui.loading')),
        { message: () => `the page behind "${step}". ${this.menu}` })
    }
    return this.#page === kind
  }

  async #click (name, path, kind) {
    const item = this.menu.item(name)
    if (!item) return
    const since = this.player.now()
    const title = this.menu.title
    this.clicks++
    this.last = `"${name}" on ${[...path, title].join(' > ')}`
    this.player.form = null
    await this.menu.clickSlot(item.slot)
    const where = `after clicking "${name}" on ${[...path, title].join(' > ')}`
    await until(() => this.player.form || !this.menu.isOpen || this.menu.title !== title, { timeout: 400 }).catch(() => {})
    if (this.menu.isOpen) await until(() => this.menu.filled && !this.menu.item(this.t('gui.loading')), { message: `the page to load ${where}` })
    // A button that closes the menu goes on, e.g. with a teleport - which would close the next menu, too. It says when it is done.
    else if (!this.player.form) await until(() => this.player.saw(/./, since, 'system'), { timeout: 3_000 }).catch(() => {})
    for (const error of ['command.error.internal', 'gui.error', 'players.gui.action.error', 'moderation.gui.action.error', 'server.gui.action.error']) {
      assert.ok(!this.player.saw(this.t(error), since), `"${this.t(error)}" ${where}`)
      assert.ok(!this.menu.item(this.t(error)), `the page shows "${this.t(error)}" ${where}`)
    }
    assert.ok(this.player.online, `disconnected ${where}: ${this.player.refused}`)
    if (this.player.form) {
      await this.player.server.tick()
      this.forms.add(this.#kind(this.player.form.title))
      assertClean(`the form ${where}`, this.player.form.texts, this.foreign)
      this.player.form.cancel()
      await sleep(100)
      return
    }
    if (this.menu.isOpen && this.menu.title !== title) {
      const next = this.#page
      if (!this.pages.has(next) && next !== kind) await this.#visit([...path, name])
    }
  }
}
