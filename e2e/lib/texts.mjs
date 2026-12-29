// Expected texts by message key instead of by wording: t('moderation.result.warn', 'Guest', 'spam')
// is the text the plugin itself would show, taken from the language files inside the tested jar.
// Rewording a message therefore breaks no scenario - a wrong language or a missing text does.

import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
import { parse } from 'yaml'

const languages = new Map()

function language (locale) {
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
    const template = language(locale)?.get(key)
    if (template === undefined) throw new Error(`There is no text ${key} in ${locale}.yml`)
    return new Text(`${key}${args.length ? ` (${args.map(String).join(', ')})` : ''} "${plain(template)}"`,
      toPattern(plain(template), args))
  }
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
        if (template[i] === "'") quoted = !quoted
      }
    } else {
      result += template[i]
    }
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
