import { ANY, assert, onDatabase, t } from '../lib/harness.mjs'
import { ProxyPlugin } from '../lib/proxy.mjs'

// Written from docs/user/network.md. There is no proxy here: what is tested is the login of the two proxy plugins to the
// database, out of their built jars, and what they read there. What a proxy makes of the answer is not.
onDatabase('mysql-proxies', { config: { 'network.enabled': true, 'network.server-name': 'lobby' } }, ({ server, database, schema, scenario }) => {
  for (const [proxy, name] of [['velocity', 'Velocity'], ['bungee', 'BungeeCord']]) {
    const plugin = new ProxyPlugin(proxy)
    const settings = { host: '127.0.0.1', port: database.port, database: schema, username: `e2e_${proxy}`, password: 'a-real-password', ssl: true }

    for (const ssl of [false, true]) {
      scenario(`the plugin for ${name} logs in ${ssl ? 'with' : 'without'} SSL and knows who is banned`, async () => {
        const [banned, other] = [`Banned_${proxy.slice(0, 3)}${ssl ? 'S' : ''}`, `Other_${proxy.slice(0, 3)}`]
        for (const player of [banned, other]) await (await server.join(player)).quit()
        await server.command(`ban ${banned} not on this network`, t('moderation.result.ban', banned, 'not on this network', ANY, ANY))

        // Nobody has logged in as this user, so the database asks for everything it can ask for.
        await database.createUser(settings.username, settings.password, schema, { only: ssl ? 'REQUIRE SSL' : '' })
        const [[login]] = await database.query(`SELECT plugin FROM mysql.user WHERE user = '${settings.username}'`)
        if (await database.isMySql8()) assert.equal(login, 'caching_sha2_password')

        const { log, warnings, players } = await plugin.check({ ...settings, ssl }, [banned, other])
        assert.deepEqual(warnings, [])
        for (const check of ['Ban check active', 'Maintenance check active', 'Network whitelist check active']) {
          assert.ok(log.some(line => line.startsWith(check)), `${check}: ${log.join('\n')}`)
        }
        assert.match(players[banned], /^BANNED .*not on this network/)
        assert.equal(players[other], 'welcome')
      }, { skip: plugin.missing })
    }

    scenario(`the plugin for ${name} closes the proxy during maintenance of the network`, async () => {
      await server.command('admin maintenance network on new world', t('server.result.network-maintenance-on', 'new world', ANY))
      try {
        assert.match((await plugin.check(settings, ['MaintGuest'])).players.MaintGuest, /^MAINTENANCE /)
      } finally {
        await server.command('admin maintenance network off', t('server.result.network-maintenance-off'))
      }
      assert.equal((await plugin.check(settings, ['MaintGuest'])).players.MaintGuest, 'welcome')
    }, { skip: plugin.missing })

    if (plugin.missing) continue
    scenario.knownBug(`the plugin for ${name} says when the password is wrong`, 'the log only says that no connection is available', async () => {
      const { warnings } = await plugin.check({ ...settings, password: 'not the password' }, [])
      assert.match(warnings.join('\n'), /Access denied for user/)
    })
  }
})
