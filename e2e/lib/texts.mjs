// Expected texts by message key instead of by wording: t('moderation.result.warn', 'Guest', 'spam')
// is the text the plugin itself would show, taken from the language files inside the tested jar.
// Rewording a message therefore breaks no scenario - a wrong language or a missing text does.

import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { parse } from 'yaml'

const languages = new Map()

/** The texts of one language by their keys, as they are in the file. */
export function textsOf (locale) {
  if (languages.size === 0) {
    const folder = process.env.E2E_LANG_DIR
    for (const file of readdirSync(folder).filter(name => name.endsWith('.yml'))) {
      const flat = new Map()
      flatten(parse(readFileSync(join(folder, file), 'utf8')), '', flat)
      languages.set(file.replace(/\.yml$/, ''), flat)
    }
  }
  return languages.get(locale)
}

function flatten (node, prefix, into) {
  for (const [key, value] of Object.entries(node ?? {})) {
    if (value !== null && typeof value === 'object' && !Array.isArray(value)) flatten(value, `${prefix}${key}.`, into)
    else into.set(prefix + key, String(value))
  }
}

/** A text to look for. Everything that takes one also takes a plain string or a regular expression. */
export class Text {
  constructor (label, pattern) {
    this.label = label
    this.pattern = pattern
  }

  toString () { return this.label }
}

/** Stands for "whatever is in this place" as an argument of t(). */
export const ANY = Symbol('any')

/** The texts of one language: texts('de_DE')('gui.close'). */
export function texts (locale) {
  return (key, ...args) => {
    const template = textsOf(locale)?.get(key)
    if (template === undefined) throw new Error(`There is no text ${key} in ${locale}.yml`)
    const text = plain(chosen(template, args))
    return new Text(`${key}${args.length ? ` (${args.map(String).join(', ')})` : ''} "${text}"`, toPattern(text, args))
  }
}

/**
 * A test for text in the wrong language: whether something shown to a player is a text of `other` that `locale`
 * words differently. Only whole texts without placeholders count, and no lower-case single words - those are
 * also names of settings and commands.
 */
export function foreignTo (locale, other) {
  const own = new Set(textsOf(locale).values().map(plain))
  const foreign = new Set(textsOf(other).values().map(plain).filter(text => /^\P{Ll}| /u.test(text) && /\p{L}{3}/u.test(text) && !text.includes('{') && !own.has(text)))
  return text => foreign.has(text)
}

export const t = texts('en_US')
export const de = texts('de_DE')

/** The text without its MiniMessage tags; a tag's quoted arguments may contain tags of their own. */
function plain (template) {
  let result = ''
  for (let i = 0; i < template.length; i++) {
    if (template[i] === '\\' && template[i + 1] === '<') {
      result += '<'
      i++
    } else if (template[i] === '<' && /^<\/?[a-z#!_]/i.test(template.slice(i, i + 3))) {
      let quoted = false
      for (i++; i < template.length && (quoted || template[i] !== '>'); i++) {
        if (template[i] !== "'") continue
        quoted = !quoted
        // In a text with placeholders one quote is written as two.
        if (template[i + 1] === "'") i++
      }
    } else {
      result += template[i]
    }
  }
  return result
}

/** The template with every {0,choice,1#one report|1<{0} reports} decided by its number; without one, anything may stand there. */
function chosen (template, args) {
  let result = ''
  for (let i = 0; i < template.length; i++) {
    const start = /^\{(\d+),choice,/.exec(template.slice(i, i + 16))
    if (!start) {
      result += template[i]
      continue
    }
    let depth = 1
    let end = i + start[0].length
    for (; depth > 0; end++) depth += { '{': 1, '}': -1 }[template[end]] ?? 0
    const number = args[Number(start[1])]
    let choice = `{${args.length}}`
    if (typeof number === 'number') {
      for (const option of template.slice(i + start[0].length, end - 1).split('|')) {
        const [, limit, sign, text] = /^(\d+)([#<])([\s\S]*)$/.exec(option)
        if (choice === `{${args.length}}` || (sign === '#' ? number >= Number(limit) : number > Number(limit))) choice = text
      }
    }
    result += choice
    i = end - 1
  }
  return result
}

function toPattern (text, args) {
  const pattern = text.split(/(\{\d+\})/).map(part => {
    const index = /^\{(\d+)\}$/.exec(part)?.[1]
    if (index === undefined) return escape(part).replaceAll("''", "'{1,2}")
    const value = args[Number(index)]
    if (value === undefined || value === ANY) return '[\\s\\S]*?'
    if (value instanceof Text) return value.pattern
    return value instanceof RegExp ? `(?:${value.source})` : escape(String(value))
  }).join('')
  return pattern
}

const escape = text => text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')

/** Whether `expected` (string, RegExp or Text) appears in `actual`. */
export function appearsIn (expected, actual) {
  if (expected instanceof RegExp) return new RegExp(expected.source, expected.flags.replace(/[gy]/g, '')).test(actual)
  if (expected instanceof Text) return new RegExp(expected.pattern).test(actual)
  return actual.includes(expected)
}

/** Whether `actual` is `expected`, no more and no less; a RegExp only has to be found. */
export function equals (expected, actual) {
  if (expected instanceof RegExp) return appearsIn(expected, actual)
  if (expected instanceof Text) return new RegExp(`^(?:${expected.pattern})$`).test(actual)
  return actual === expected
}
