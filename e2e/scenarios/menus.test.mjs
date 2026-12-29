import { ANY, appearsIn, assert, de, foreignTo, sleep, suite, t, until } from '../lib/harness.mjs'

const MODULES = ['players', 'moderation', 'reports', 'chat', 'nick', 'server', 'worlds', 'whitelist', 'performance', 'audit-log', 'settings']
const TITLES = {
  players: 'players.gui.home.title',
  moderation: 'moderation.gui.home.title',
  reports: 'reports.gui.list.title',
  chat: 'chat.gui.title',
  nick: 'nick.gui.title',
  server: 'server.gui.home.title',
  worlds: 'worlds.gui.home.title',
  whitelist: 'whitelist.gui.home.title',
  performance: 'performance.gui.home.title',
  'audit-log': 'audit.gui.title',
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
  })

  scenario('the main menu only offers what somebody may use', async () => {
    const helper = await server.join('MenuHelper', { permissions: ['menu.open', 'reports.view'] })
    const guest = await server.join('MenuGuest')
    const menu = await helper.open('/admin', t('gui.main-menu.title'))
    assert.ok(menu.item(t('menu.core.reports.name')))
    for (const module of MODULES.filter(name => name !== 'reports')) {
      assert.equal(menu.item(t(`menu.core.${module}.name`)), undefined, module)
    }
    await guest.run('/admin', /./)
    assert.ok(!guest.menu.isOpen)
  })

  scenario.knownBug('a page left while its button is still working does not come back',
    'pages reopen themselves when an action is done, without checking whether they are still open', async () => {
    const admin = await server.join('LeftThePage', { op: true })
    const other = t('gui.main-menu.title')
    const world = t('worlds.gui.home.title')
    const ways = {
      'closing the menu': { leave: () => admin.menu.close(), still: () => !admin.menu.isOpen },
      'opening the main menu': { leave: () => admin.open('/admin', other), still: () => admin.menu.isOpen && appearsIn(other, admin.menu.title) }
    }
    const back = []
    for (const [way, { leave, still }] of Object.entries(ways)) {
      await admin.open('/admin', other)
      await admin.menu.open(t('menu.core.worlds.name'), world)
      await admin.menu.open(/^world$/, /^world$/)
      const spawn = admin.menu.items.find(item => item.lore.some(line => appearsIn(t('worlds.gui.buttons.set-spawn'), line)))
      const since = admin.now()
      // A slow database: the button is only done when its entry in the audit log is written.
      const lock = server.lockDatabase()
      try {
        await admin.menu.clickSlot(spawn.slot)
        await server.tick()
        await leave()
        assert.ok(still(), way)
      } finally {
        lock.release()
      }
      await admin.sees(t('worlds.result.spawn-set', ANY, ANY), { since })
      await sleep(1_500)
      if (!still()) back.push(`${way}: ${admin.menu}`)
    }
    assert.deepEqual(back, [], 'the page opened again by itself')
  })

  scenario('every page and form behind the menus opens without an error', async () => {
    await fill(server, 'en')
    const crawler = new Crawler(await server.join('Crawl_en', { op: true }), t)
    await crawler.run()
    crawler.report()
    assert.ok(crawler.pages.size > 40, `only ${crawler.pages.size} pages: ${[...crawler.pages].join(', ')}`)
    assert.ok(crawler.forms.size > 12, `only ${crawler.forms.size} forms: ${[...crawler.forms].join(', ')}`)
  })

  scenario('a German game gets German pages only, on a server that speaks English', async () => {
    await fill(server, 'de')
    const crawler = new Crawler(await server.join('Crawl_de', { op: true, language: 'de_de' }), de,
      { depth: 2, foreign: foreignTo('de_DE', 'en_US') })
    await crawler.run()
    crawler.report()
    assert.ok(crawler.pages.size > 25, `only ${crawler.pages.size} pages: ${[...crawler.pages].join(', ')}`)
  })
})

/** Something to show on every list: players online and offline, punishments, reports, notes, whitelist entries. */
async function fill (server, suffix) {
  // An earlier crawl switched on what it could.
  await server.query('admin whitelist off')
  await server.query('admin chat unlock')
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

/** Nothing on a page or form may show a missing text, an unfilled placeholder, raw markup or another language. */
function assertClean (where, texts, foreign = () => false) {
  for (const text of texts) {
    assert.doesNotMatch(text, /\[missing: |\{\d+\}|<\/?(?:red|green|gray|white|gold|aqua|yellow|bold)>|\bnull\b/, `on ${where}`)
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
      'moderation.gui.home.staffmode-enter'
    ].map(key => texts(key))
    this.never.push(texts('gui.main-menu.toggle-off', texts('moderation.toggle.staff-mode')))
  }

  get menu () { return this.player.menu }

  async run () {
    await this.#home()
    await this.#visit([])
  }

  report () {
    console.log(`${this.player.name}: ${this.clicks} clicks, ${this.pages.size} kinds of pages, ${this.forms.size} kinds of forms`)
    if (process.env.E2E_VERBOSE) console.log(`  Pages: ${[...this.pages].join(', ')}\n  Forms: ${[...this.forms].join(', ')}`)
  }

  async #home () { await this.player.open('/admin', this.t('gui.main-menu.title')) }

  /** Everything worth a click on the page that is open now, then on to what it leads to. */
  async #visit (path) {
    assertClean(`the page "${this.menu.title}"`, this.menu.texts, this.foreign)
    const kind = this.#kind(this.menu.title)
    this.pages.add(kind)
    if (path.length >= this.depth) return
    for (const name of this.#candidates(kind)) {
      if (!await this.#goTo(path, kind)) return
      await this.#click(name, path, kind)
    }
  }

  /** A page is the same kind for every player, report or world. */
  #kind (title) {
    return title.replace(/(?:Seed|Other|Crawl)_\w+/g, '*').replace(/MenuAdmin|MenuHelper|MenuGuest/g, '*').replace(/#\d+/g, '#').replace(/world\w*/, 'world')
  }

  #candidates (kind) {
    const items = this.menu.items.filter(item => item.slot !== 4 && !this.never.some(text => appearsIn(text, item.name)))
    // Settings have a test of their own; changing all of them here would change what the crawl sees.
    if (appearsIn(this.t('settings.gui.section.title', ANY), kind)) return items.slice(0, 1).map(item => item.name)
    // One or two entries stand for a whole list.
    const list = this.menu.item(this.t('gui.page-indicator'))
    let entries = 0
    return items.filter(item => !list || item.slot >= 45 || item.slot < 9 || ++entries <= 2).map(item => item.name)
  }

  /** Back to the page at the end of `path`, from wherever the last click led. */
  async #goTo (path, kind) {
    this.player.form?.cancel()
    if (this.menu.isOpen && this.#kind(this.menu.title) === kind) return true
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
    return this.#kind(this.menu.title) === kind
  }

  async #click (name, path, kind) {
    const item = this.menu.item(name)
    if (!item) return
    const since = this.player.now()
    const title = this.menu.title
    this.clicks++
    this.player.form = null
    await this.menu.clickSlot(item.slot)
    const where = `after clicking "${name}" on ${[...path, title].join(' > ')}`
    await until(() => this.player.form || !this.menu.isOpen || this.menu.title !== title, { timeout: 400 }).catch(() => {})
    if (this.menu.isOpen) await until(() => this.menu.filled && !this.menu.item(this.t('gui.loading')), { message: `the page to load ${where}` })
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
      const next = this.#kind(this.menu.title)
      if (!this.pages.has(next) && next !== kind) await this.#visit([...path, name])
    }
  }
}
