import { ANY, assert, network, t, until } from '../lib/harness.mjs'

// Written from docs/user/network.md: reports, maintenance and the whitelist of the network.
network('network-together', { config: { 'reports.cooldown': '0s', 'maintenance.kick-message': '§cBack soon, promised' } }, ({ lobby, survival, scenario }) => {
  scenario('a report from one server reaches the staff on the other, who deal with it, and the reporter is told', async () => {
    const helper = await survival.join('RepHelper', { permissions: ['reports.view', 'reports.manage'] })
    const bystander = await survival.join('RepBystander')
    const guest = await lobby.join('RepGuest')
    await lobby.join('RepGriefer')
    const since = { helper: helper.now(), bystander: bystander.now() }
    await guest.run('/report RepGriefer broke my house', t('reports.filed', 'RepGriefer'))
    const notice = await helper.sees(/broke my house/, { since: since.helper })
    for (const part of ['lobby', 'RepGuest', 'RepGriefer']) assert.ok(notice.includes(part), `"${part}" is not in "${notice}"`)
    const id = /#(\d+)/.exec(notice)[1]
    await helper.run('/admin reports open', t('commands.reports.entry', id, 'RepGriefer', 'RepGuest', 'broke my house', ANY))

    await helper.run(`/admin reports claim ${id}`, t('reports.claimed', id, 'RepGriefer'))
    const before = guest.now()
    await helper.run(`/admin reports resolve ${id} rebuilt it`, t('reports.resolved', id, 'RepGriefer'))
    await guest.sees(t('reports.notify.reporter-resolved', 'broke my house'), { since: before })
    // The other server does not offer it as open any more.
    const other = await lobby.join('RepOther', { permissions: ['reports.view', 'reports.manage'] })
    await other.run(`/admin reports reject ${id}`, t('reports.action.already-closed', id))
    await other.run('/admin reports open', t('commands.reports.none-open'))
    assert.ok(!bystander.saw('broke my house', since.bystander), 'a guest was told')
  })

  scenario('maintenance of the network closes every server, that of one server only this one', async () => {
    const admin = await lobby.join('MaintAdmin', { op: true })
    const guest = await survival.join('MaintGuest')
    await admin.run('/admin maintenance on', t('server.result.maintenance-on', ANY, ANY))
    assert.match((await lobby.tryJoin('MaintOther')).refused, /Back soon, promised/)
    await survival.join('MaintOther')
    await admin.run('/admin maintenance off', t('server.result.maintenance-off'))

    await admin.run('/admin maintenance network on kick new world', t('server.result.network-maintenance-on-kick', 'new world', ANY))
    assert.match(await guest.kicked(), /Back soon, promised/)
    for (const server of [lobby, survival]) assert.match((await server.tryJoin('MaintGuest')).refused, /Back soon, promised/, server.which)
    const staff = await survival.join('MaintStaff', { op: true })
    await staff.run('/admin maintenance network status', t('commands.maintenance.network-status-on', 'new world', ANY))

    await staff.run('/admin maintenance network allow MaintGuest', t('commands.maintenance.allow-added', 'MaintGuest'))
    await letsIn(lobby, 'MaintGuest')
    assert.ok((await lobby.tryJoin('MaintOther')).refused, 'somebody else gets in')
    await staff.run('/admin maintenance network off', t('server.result.network-maintenance-off'))
    await letsIn(lobby, 'MaintOther')
  })

  scenario('the whitelist of the network counts on every server and leaves everybody online where they are', async () => {
    const admin = await lobby.join('ListAdmin', { op: true })
    const guest = await survival.join('ListGuest')
    await survival.join('ListFriend')
    await admin.run('/admin whitelist network add ListFriend', t('whitelist.result.network-added', 'ListFriend'))
    await admin.run('/admin whitelist network add ListAdmin', t('whitelist.result.network-added', 'ListAdmin'))
    await admin.run('/admin whitelist network on', t('whitelist.result.network-enabled', 2))
    await until(async () => (await survival.tryJoin('ListStranger')).refused, { message: 'survival to refuse a stranger' })
    assert.match((await lobby.tryJoin('ListStranger')).refused, /not on the list/)
    assert.ok(guest.online, 'somebody online was removed')
    await letsIn(lobby, 'ListFriend')

    await admin.run('/admin whitelist network remove ListFriend', t('whitelist.result.network-removed', 'ListFriend'))
    await until(async () => (await survival.tryJoin('ListFriend')).refused, { message: 'survival to refuse who was removed from the list' })
    await admin.run('/admin whitelist network off', t('whitelist.result.network-disabled'))
    await letsIn(survival, 'ListStranger')
  })

  /** The other server learns of a change within about a second. */
  async function letsIn (server, name) {
    await until(async () => !(await server.tryJoin(name)).refused, { message: `${server.which} to let ${name} in` })
  }
})
