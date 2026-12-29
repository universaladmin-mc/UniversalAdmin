import { assert, suite, t, until } from '../lib/harness.mjs'

const ON = t('moderation.result.godmode', t('moderation.gui.status.on'))
const OFF = t('moderation.result.godmode', t('moderation.gui.status.off'))

suite('godmode', ({ server, scenario }) => {
  scenario('godmode blocks damage, and ends with the second /god', async () => {
    const admin = await server.join('GodAdmin', { op: true })
    await vulnerable('GodAdmin')
    await admin.run('/god', ON)
    await invulnerable('GodAdmin')
    await admin.run('/god', OFF)
    await vulnerable('GodAdmin')
  })

  scenario('godmode survives rejoining and a restart, and can be switched off afterwards', async () => {
    let admin = await server.join('GodKeeper', { op: true })
    await admin.run('/god', ON)
    admin = await admin.rejoin()
    await invulnerable('GodKeeper')
    await assertShown(admin, true)
    await server.restart()
    admin = await server.join('GodKeeper')
    await invulnerable('GodKeeper')
    await assertShown(admin, true)
    // Must be one switch, not two: the plugin has to know that it was still on.
    await admin.run('/god', OFF)
    await vulnerable('GodKeeper')
    admin = await admin.rejoin()
    await vulnerable('GodKeeper')
    await assertShown(admin, false)
  })

  async function assertShown (admin, on) {
    const menu = await admin.open('/admin', t('gui.main-menu.title'))
    await menu.find(t(`gui.main-menu.toggle-${on ? 'on' : 'off'}`, t('moderation.toggle.godmode')))
    await menu.close()
  }

  async function invulnerable (name) {
    await joinProtectionOver(name)
    const health = await healthOf(name)
    await server.query(`damage ${name} 4 minecraft:generic`)
    assert.equal(await healthOf(name), health, `${name} was hurt`)
  }

  async function vulnerable (name) {
    await until(async () => {
      const health = await healthOf(name)
      await server.query(`damage ${name} 2 minecraft:generic`)
      return await healthOf(name) < health
    }, { message: `${name} to be hurt` })
    await server.query(`effect give ${name} minecraft:instant_health 1 5`)
  }

  /** A player who just joined cannot be hurt for three seconds, with or without godmode. */
  async function joinProtectionOver (name) {
    await server.join('Yardstick')
    await vulnerable('Yardstick')
  }

  async function healthOf (name) { return parseFloat(await server.nbt(name, 'Health')) }
})
