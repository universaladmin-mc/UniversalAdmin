import { assert, suite, t, until } from '../lib/harness.mjs'

/** The plugin looks every two seconds; the rest is for a slow machine. */
const SOON = { timeout: 4_000 }
const LOST = toggle => t('moderation.enforcement.permission-lost', t(`moderation.toggle.${toggle}`))

suite('lost-permission', ({ server, scenario }) => {
  scenario('/deop ends vanish and godmode within seconds', async () => {
    const guest = await server.join('Witness')
    const former = await server.join('Former', { op: true })
    await former.run('/vanish', t('moderation.result.vanish-on'))
    await former.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    await until(() => !guest.lists('Former'), { message: 'the player to vanish' })

    const since = former.now()
    await server.query('deop Former')
    await until(() => guest.lists('Former'), { ...SOON, message: 'the player to be visible again' })
    await until(async () => await server.nbt('Former', 'Invulnerable') === '0b', { ...SOON, message: 'godmode to end' })
    await former.sees(LOST('vanish'), { since })
    await former.sees(LOST('godmode'), { since })

    // Neither comes back with the next login, nor with the rank.
    const again = await former.rejoin()
    await until(() => guest.lists('Former'), { message: 'the player to be visible after rejoining' })
    assert.equal(await server.nbt('Former', 'Invulnerable'), '0b')
    await server.query('op Former')
    await again.run('/vanish', t('moderation.result.vanish-on'))
    await again.run('/vanish', t('moderation.result.vanish-off'))
  })

  scenario('/deop ends staff mode and gives the inventory back', async () => {
    const guest = await server.join('StaffWitness')
    const former = await server.join('FormerStaff', { op: true })
    await server.query('item replace entity FormerStaff hotbar.2 with minecraft:emerald 9')
    await server.query('xp set FormerStaff 4 levels')
    const before = await server.belongings('FormerStaff')
    await former.run('/staff', t('moderation.result.staffmode-enter'))
    await until(() => !guest.lists('FormerStaff'), { message: 'staff mode to vanish the player' })

    const since = former.now()
    await server.query('deop FormerStaff')
    await former.sees(LOST('staff-mode'), { since, ...SOON })
    assert.deepEqual(await server.belongings('FormerStaff'), before)
    await until(() => guest.lists('FormerStaff'), { message: 'the player to be visible again' })
    assert.equal(await server.nbt('FormerStaff', 'Invulnerable'), '0b')
  })

  scenario('who loses the permission while offline comes back as a normal player', async () => {
    const guest = await server.join('OfflineWitness')
    let former = await server.join('OfflineFormer', { op: true })
    await former.run('/vanish', t('moderation.result.vanish-on'))
    await former.run('/god', t('moderation.result.godmode', t('moderation.gui.status.on')))
    await former.quit()
    await server.query('deop OfflineFormer')
    former = await server.join('OfflineFormer')
    await until(() => guest.lists('OfflineFormer'), { ...SOON, message: 'the player to be visible' })
    await until(async () => await server.nbt('OfflineFormer', 'Invulnerable') === '0b', { ...SOON, message: 'godmode to end' })
  })
})
