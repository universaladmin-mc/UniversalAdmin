import assert from 'node:assert/strict'
import { test } from 'node:test'
import { problems } from './lib/names.mjs'

const TEXTS = new Map([['moderation.result.kick', ''], ['alerts.kind.xray.name', ''], ['schedule.started', '']])
const found = (code, exported = () => null) => problems(code, { texts: () => TEXTS, exported }).map(({ line, text }) => `${line}: ${text}`)

test('a name that is nowhere defined', () => {
  assert.deepEqual(found(`
    import { suite } from '../lib/harness.mjs'
    async function planTask () {}
    suite('schedule', async () => { await plan() })`), ['4: plan is not defined'])
  assert.deepEqual(found('missing = 1; `${other}`; ({ short })'), ['1: missing is not defined', '1: other is not defined', '1: short is not defined'])
})

test('names are defined where they can be seen, and nowhere else', () => {
  assert.deepEqual(found(`
    import whole, { some as renamed } from 'mineflayer'
    import * as all from 'node:fs'
    const { a, b: { c = a, ...rest }, [a]: d } = whole
    let [first, , ...others] = [renamed, all, c, d, rest]
    for (const [key, value] of Object.entries({ first })) others.push(key, value)
    for (let i = 0; i < 3; i++) others.push(i)
    label: for (const x in others) { if (x) continue label }
    function outer (p, { q = p } = {}) { inner(q, arguments); function inner (...all) { return all } var late = 1 }
    class Helper extends outer { #secret = first; static made = new Helper(); get secret () { return this.#secret } run () { return super.run() } }
    const Named = class Own { again () { return Own } }
    try { new Helper() } catch ({ message }) { console.log(message, process.env.X, import.meta.url) }
    try { Named() } catch { typeof perhaps === 'undefined' }
    switch (first) { case 1: { const only = 1; setTimeout(() => only) } }
    export { first as public }
    export default function () { return a.b.c?.d }`), [])
  assert.deepEqual(found('{ const inside = 1; inside }\ninside\nfor (const i of []) {}\ni\n(own => own)()\nown'),
    ['2: inside is not defined', '4: i is not defined', '6: own is not defined'])
  assert.deepEqual(found('function f () { if (f) { var hoisted = 1 } return hoisted }\nhoisted'), ['2: hoisted is not defined'])
})

test('what another file does not export', () => {
  const exported = file => file === '../lib/harness.mjs' ? new Set(['suite']) : null
  assert.deepEqual(found("import { suite, joinKnown as join } from '../lib/harness.mjs'\nimport { parse } from 'yaml'", exported),
    ['1: ../lib/harness.mjs does not export joinKnown'])
  assert.deepEqual(found("export { default as assert } from 'node:assert/strict'\nexport { suite, network as both } from '../lib/harness.mjs'", exported),
    ['2: ../lib/harness.mjs does not export network'])
})

test('texts that are not there', () => {
  assert.deepEqual(found(`
    const t = String, SCHEDULE = 'schedule', kind = 'nothing', on = true
    for (const key of []) t('moderation.result.kick', 'Guest'); t(on ? 'schedule.started' : 'schedule.stopped')
    t('moderation.result.kicked'); for (const kind of ['alerts']) t(\`\${kind}.kind.xray.name\`)
    for (const key of []) { t(key); t(\`alerts.kind.\${key}.name\`); t(\`\${SCHEDULE}.started\`) }
    for (const key of []) t(\`alerts.kind.\${key}.title\`)
    t(\`\${SCHEDULE}.moved\`)`), [
    '3: there is no text schedule.stopped', '4: there is no text moderation.result.kicked',
    '6: there is no text alerts.kind.*.title', '7: there is no text schedule.moved'])
})

test('a file that cannot be read says where', () => {
  assert.match(found('const a = 1\nconst b = (').join(), /^2: Unexpected token/)
})
