import { ANY, assert, de, suite, t, until } from '../lib/harness.mjs'

suite('language', ({ server, scenario }) => {
  scenario('everybody reads replies, menus and notifications in the language of their game', async () => {
    const german = await server.join('GermanMod', { op: true, language: 'de_de' })
    const english = await server.join('EnglishMod', { op: true })
    // A language the plugin has no texts in: the server's.
    const french = await server.join('FrenchMod', { op: true, language: 'fr_fr' })
    const guest = await server.join('GermanGuest', { language: 'de_de' })
    const since = { english: english.now(), french: french.now(), guest: guest.now() }

    await german.run('/warn GermanGuest caps', de('moderation.result.warn', 'GermanGuest', 'caps'))
    await guest.sees(de('moderation.enforcement.warned', 'caps'), { since: since.guest })
    await english.sees(t('moderation.notify.warn', 'GermanMod', 'GermanGuest', 'caps'), { since: since.english })
    await french.sees(t('moderation.notify.warn', 'GermanMod', 'GermanGuest', 'caps'), { since: since.french })

    const now = german.now()
    await english.run('/warn GermanGuest again', t('moderation.result.warn', 'GermanGuest', 'again'))
    await german.sees(de('moderation.notify.warn', 'EnglishMod', 'GermanGuest', 'again'), { since: now })

    const menu = await german.open('/admin', de('gui.main-menu.title'))
    assert.ok(menu.item(de('menu.core.players.name')), String(menu))
    assert.ok((await english.open('/admin', t('gui.main-menu.title'))).item(t('menu.core.players.name')), String(english.menu))
  })

  scenario('a kick is in the language of the player, whoever kicks', async () => {
    const german = await server.join('KickedGerman', { language: 'de_de' })
    await server.command('kick KickedGerman enough', t('moderation.result.kick', 'KickedGerman', 'enough'))
    assert.match(await german.kicked(), new RegExp(de('moderation.enforcement.kicked', 'enough').pattern))
  })

  scenario('changing the language in the game counts at once', async () => {
    const player = await server.join('Switcher', { op: true })
    await player.run('/checkban Switcher', t('commands.check.warnings', 0))
    player.bot.setSettings({ locale: 'de_de' })
    await until(async () => {
      const since = player.now()
      player.say('/checkban Switcher')
      await player.sees(de('commands.check.warnings', 0), { since, timeout: 1_000 })
      return true
    }, { message: 'the reply to be German' })
  })

  scenario('with one language for all, the game\\'s language does not matter', async () => {
    server.configure({ 'general.language': 'de_DE', 'general.per-player-language': false })
    await server.command('admin reload', /./)
    const english = await server.join('OneForAll', { op: true })
    await english.run('/checkban OneForAll', de('commands.check.warnings', 0))
    await english.open('/admin', de('gui.main-menu.title'))
    server.configure({ 'general.language': 'en_US', 'general.per-player-language': true })
    await server.command('admin reload', new RegExp(`${t('command.reload.success', ANY).pattern}|${de('command.reload.success', ANY).pattern}`))
  })
})
