import { ANY, assert, suite, t, until } from '../lib/harness.mjs'

suite('worlds', ({ server, scenario }) => {
  scenario('clearing entities removes ordinary ones and keeps what belongs to somebody', async () => {
    const rider = await server.join('EntityRider', { op: true })
    await server.query('tp EntityRider 8.5 -60 8.5')
    await server.query('setblock 5 -60 5 minecraft:oak_fence')
    const summon = async (type, tag, data = '') =>
      assert.match(await server.query(`summon minecraft:${type} 6 -60 6 {Tags:["${tag}"]${data && `,${data}`}}`), /Summoned/, `${type} ${data}`)
    for (let i = 0; i < 3; i++) await summon('pig', 'ordinary')
    await summon('cow', 'ordinary')
    await summon('item', 'ordinary', 'Item:{id:"minecraft:dirt",count:1},PickupDelay:32000s')
    await summon('chest_minecart', 'ordinary')
    await summon('pig', 'named', 'CustomName:"Babe"')
    await summon('pig', 'leashed', 'leash:[I;5,-60,5]')
    await summon('pig', 'ridden')
    await summon('horse', 'ridden_tame', 'Tame:1b')
    // Neither named nor tame, and yet somebody's.
    await summon('pig', 'saddled', 'equipment:{saddle:{id:"minecraft:saddle",count:1}}')
    await summon('happy_ghast', 'harnessed', 'NoAI:1b,equipment:{body:{id:"minecraft:red_harness",count:1}}')
    await summon('donkey', 'with_chest', 'ChestedHorse:1b')
    await summon('chest_minecart', 'full', 'Items:[{Slot:0b,id:"minecraft:diamond",count:1}]')
    await summon('villager', 'protected')
    await summon('item_display', 'placed', 'item:{id:"minecraft:stone",count:1}')
    // The pickup delay that never ends: an item a shop shows. And a monster on its way to a farm.
    await summon('item', 'shown', 'Item:{id:"minecraft:emerald",count:1},PickupDelay:32767s')
    await summon('minecart', 'carrying', 'Passengers:[{id:"minecraft:shulker",Tags:["carried"],NoAI:1b}]')
    assert.match(await server.query('ride EntityRider mount @e[tag=ridden,limit=1]'), /started riding/)
    await server.tick()
    const left = async tag => Number(/count: (\d+)/i.exec(await server.query(`execute if entity @e[tag=${tag}]`))?.[1] ?? 0)
    const kept = ['named', 'leashed', 'ridden', 'ridden_tame', 'saddled', 'harnessed', 'with_chest', 'full', 'protected', 'placed', 'shown', 'carrying', 'carried']
    for (const tag of kept) assert.equal(await left(tag), 1, `${tag} is not there to begin with`)
    assert.equal(await left('ordinary'), 6)

    // One type first, and only after "confirm".
    await rider.run('/admin entities clear pig', t('commands.entities.preview', 3))
    assert.equal(await left('ordinary'), 6)
    await rider.run('/admin entities clear pig confirm', t('performance.result.entities-cleared', 3, ANY, ANY))
    assert.equal(await left('ordinary'), 3)
    for (const tag of kept) assert.equal(await left(tag), 1, `${tag} is gone after clearing pigs`)

    await rider.run('/admin entities clear all world confirm', t('performance.result.entities-cleared', ANY, ANY, ANY))
    assert.equal(await left('ordinary'), 0)
    for (const tag of kept) assert.equal(await left(tag), 1, `${tag} is gone after clearing everything`)
    assert.ok(rider.online)
    await rider.run('/admin entities clear pigg confirm', t('commands.entities.unknown-type', 'pigg'))
  })

  scenario('a game rule takes effect, and a misspelled rule or value is refused', async () => {
    const admin = await server.join('RuleAdmin', { op: true })
    await admin.run('/admin world world gamerule keepInventry true', t('worlds.action.unknown-gamerule', 'keepInventry'))
    await admin.run('/admin world world gamerule keepInventory yes', t('worlds.action.invalid-gamerule-value', 'yes', ANY))
    assert.equal(await keepsInventory(), false)
    // The name the game had for it before 1.21.11, and the one it has since.
    await admin.run('/admin world world gamerule keepInventory true', t('worlds.result.gamerule-set', 'world', ANY, t('gui.on')))
    assert.equal(await keepsInventory(), true)
    await admin.run('/admin world gamerule keepInventory false', t('worlds.result.gamerule-set', 'world', ANY, t('gui.off')))
    assert.equal(await keepsInventory(), false)
    await admin.run('/admin world world gamerule randomTickSpeed many', t('worlds.action.invalid-gamerule-value', 'many', ANY))
    await admin.run('/admin world world gamerule randomTickSpeed 5', t('worlds.result.gamerule-set', 'world', ANY, '5'))
    await admin.run('/admin world world gamerule randomTickSpeed 3', t('worlds.result.gamerule-set', 'world', ANY, '3'))
  })

  scenario('taking back a game rule leaves alone what somebody else chose since', async () => {
    const admin = await server.join('UndoAdmin', { op: true })
    await admin.open('/admin', t('gui.main-menu.title'))
    await admin.menu.open(t('menu.core.worlds.name'), t('worlds.gui.home.title'))
    await admin.menu.open(/^world$/, /^world$/)
    await admin.menu.open(t('worlds.gui.buttons.gamerules'), t('worlds.gui.gamerules.title', 'world'))
    const set = async value => {
      await admin.menu.click(/./, { where: item => item.lore.some(line => /^players_?sleeping_?percentage$/i.test(line)) })
      ;(await admin.asked()).submit({ value: String(value) })
    }
    const since = admin.now()
    await set(7)
    await admin.sees(t('worlds.result.gamerule-set', 'world', ANY, '7'), { since })
    assert.equal(await asleep(), 7)
    await server.command('admin world world gamerule playersSleepingPercentage 9', t('worlds.result.gamerule-set', 'world', ANY, '9'))
    await admin.press(t('gui.undo.button'), { since })
    await admin.sees(t('gui.changed-meanwhile', ANY, '9'), { since })
    assert.equal(await asleep(), 9)

    // Nobody touched it after this one.
    await admin.menu.click(t('gui.refresh'))
    const again = admin.now()
    await set(100)
    await admin.press(t('gui.undo.button'), { since: again })
    await until(async () => await asleep() === 9, { message: 'the rule to be back' })
    await server.command('admin world world gamerule playersSleepingPercentage 100', t('worlds.result.gamerule-set', 'world', ANY, '100'))
  })

  scenario('a world border takes effect, and one out of range is refused', async () => {
    const admin = await server.join('BorderAdmin', { op: true })
    const size = async () => Number(/(\d+) block/.exec(await server.query('worldborder get'))[1])
    const before = await size()
    for (const wrong of ['0', '-5', '99999999999', 'NaN', '1e400']) {
      const since = admin.now()
      admin.say(`/admin world world border ${wrong}`)
      await until(() => admin.saw(/./, since, 'system'), { message: `an answer to ${wrong}` })
      assert.equal(await size(), before, `${wrong} was accepted`)
      assert.ok(!admin.saw(t('command.error.internal'), since), `internal error for ${wrong}`)
    }
    await admin.run('/admin world world border 99999999999', t('worlds.action.border-size-range', ANY, ANY))
    await admin.run('/admin world world border 500', t('worlds.result.border-size', 'world', '500'))
    assert.equal(await size(), 500)
    await admin.run('/admin world world border center 99999999999 0', t('worlds.action.border-center-range', ANY))
    await admin.run('/admin world world border center 100 -100', t('worlds.result.border-center', 'world', '100', '-100'))
    await admin.run('/admin world world border center 0 0', t('worlds.result.border-center', 'world', '0', '0'))
    await admin.run(`/admin world world border ${before}`, t('worlds.result.border-size', 'world', ANY))
    assert.equal(await size(), before)
  })

  scenario('time, weather and difficulty are what was asked for', async () => {
    const admin = await server.join('TimeAdmin', { op: true })
    const run = async (command, answer) => {
      const since = admin.now()
      await admin.run(`/admin world world ${command}`, answer)
      assert.ok(!admin.saw(t('command.error.internal'), since))
    }
    await run('difficulty hard', t('worlds.result.difficulty-set', 'world', ANY))
    assert.match(await server.query('difficulty'), /Hard/)
    await run('difficulty peaceful', t('worlds.result.difficulty-set', 'world', ANY))
    assert.match(await server.query('difficulty'), /Peaceful/)
    // The sky takes five seconds to change.
    await run('weather thunder', t('worlds.result.weather-set', 'world', ANY))
    await until(thunders, { message: 'the thunderstorm' })
    await run('weather clear', t('worlds.result.weather-set', 'world', ANY))
    await until(async () => !await thunders(), { message: 'the thunderstorm to end' })
  })

  /** Asks the game itself, by whichever key this version has for the kind of a predicate. */
  async function thunders () {
    for (const kind of ['condition', 'type']) {
      const answer = await server.query(`execute if predicate {${kind}:"minecraft:weather_check",thundering:true}`)
      const result = /test (passed|failed)/i.exec(answer)?.[1]
      if (result) return result.toLowerCase() === 'passed'
    }
    throw new Error('the game does not say whether it thunders')
  }

  /** Asks the game itself, by whichever name this version knows the rule. */
  async function rule (...names) {
    for (const name of names) {
      const found = /currently set to:? (\w+)/.exec(await server.query(`gamerule ${name}`))
      if (found) return found[1]
    }
    throw new Error(`the game knows no rule ${names}`)
  }

  const keepsInventory = async () => await rule('keep_inventory', 'keepInventory') === 'true'
  const asleep = async () => Number(await rule('players_sleeping_percentage', 'playersSleepingPercentage'))
})
