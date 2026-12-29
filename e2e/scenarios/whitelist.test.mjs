import { ANY, assert, sleep, suite, t, until } from '../lib/harness.mjs'

suite('whitelist', ({ server, scenario }) => {
  scenario('only who is listed gets in, also somebody who has never been here', async () => {
    const admin = await server.join('WlAdmin', { op: true })
    await admin.run('/admin whitelist on', t('whitelist.result.enabled', ANY))
    assert.match((await server.tryJoin('Newcomer')).refused, /white-?list/i)
    await admin.run('/admin whitelist add Newcomer', t('whitelist.result.added', 'Newcomer'))
    await server.join('Newcomer')
    await admin.run('/admin whitelist list', /Newcomer/)
    await admin.run('/admin whitelist remove Newcomer', t('whitelist.result.removed', 'Newcomer'))
    const player = await server.tryJoin('Newcomer')
    assert.match(player.refused, /white-?list/i)
    await admin.run('/admin whitelist remove Newcomer', t('commands.whitelist.not-listed', 'Newcomer'))
    await admin.run('/admin whitelist off', t('whitelist.result.disabled'))
    await server.join('Newcomer')
  })

  scenario('temporary access ends on its own', async () => {
    const admin = await server.join('TempAdmin', { op: true })
    await admin.run('/admin whitelist on', t('whitelist.result.enabled', ANY))
    await admin.run('/admin whitelist add Visitor 5s trial', t('whitelist.result.added-temporary', 'Visitor', ANY))
    const visitor = await server.join('Visitor')
    await visitor.quit()
    await sleep(5_000)
    await until(async () => (await server.tryJoin('Visitor')).refused, { message: 'the access to end' })
    await admin.run('/admin whitelist off', t('whitelist.result.disabled'))
  })

  scenario('the whitelist of the game and the menu know the same players', async () => {
    const admin = await server.join('SyncAdmin', { op: true })
    await server.query('whitelist add VanillaFriend')
    await admin.run('/admin whitelist list', /VanillaFriend/)
    await admin.run('/admin whitelist add MenuFriend', t('whitelist.result.added', 'MenuFriend'))
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.open(t('menu.core.whitelist.name'), t('whitelist.gui.home.title'))
    await menu.open(t('whitelist.gui.home.members'), t('whitelist.gui.members.title'))
    for (const friend of ['VanillaFriend', 'MenuFriend']) {
      assert.ok(menu.names.some(name => name.includes(friend)), `${friend}: ${menu}`)
    }
  })

  scenario.knownBug('the own list of the game has the name of somebody added by UniversalAdmin who was never here',
    'DefaultWhitelistService.named() only finds names in the user cache, and on an offline-mode server they never get there: whitelist.json has "name": ""',
    async () => {
      await server.command('admin whitelist add NeverHere', t('whitelist.result.added', 'NeverHere'))
      assert.match(await server.query('whitelist list'), /NeverHere/)
    })
})
