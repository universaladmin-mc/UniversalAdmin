// The menu or form a client has open, as data: every slot with its item, and every text with its colours.

import { createRequire } from 'node:module'
import nbt from 'prismarine-nbt'

const require = createRequire(import.meta.url)

/** Names the game itself translates (game modes, effects ...) - the client library only knows the English ones. */
const GAME_TEXTS = require('minecraft-data')(process.env.E2E_CLIENT_VERSION ?? '1.21.11').language

/** The items the game shows a glint on without being told to. */
const ALWAYS_GLINTS = new Set(['nether_star', 'enchanted_book', 'enchanted_golden_apple', 'experience_bottle', 'end_crystal', 'written_book', 'debug_stick'])

/**
 * A text component as a list of pieces: {text, color, bold, italic, underlined, strikethrough, obfuscated, game}.
 * `game` marks what the player's own game translates; here it is always English.
 */
export function rich (component, style = {}) {
  if (component === null || component === undefined) return []
  if (typeof component === 'string') {
    if (/^\s*[[{"]/.test(component)) {
      try {
        return rich(JSON.parse(component), style)
      } catch {
        // Just a text that starts with a bracket.
      }
    }
    return component ? [{ text: component, ...style }] : []
  }
  if (typeof component !== 'object') return [{ text: String(component), ...style }]
  if (Array.isArray(component)) return component.flatMap(part => rich(part, style))
  if (typeof component.type === 'string' && 'value' in component) return rich(nbt.simplify(component), style)
  if (component.json) return rich(component.json, style)
  const own = { ...style }
  if (component.color) own.color = component.color
  for (const key of ['bold', 'italic', 'underlined', 'strikethrough', 'obfuscated']) {
    if (component[key] === undefined) continue
    if (Number(component[key])) own[key] = true
    else delete own[key]
  }
  const pieces = component.translate ? translated(component, own) : rich(component.text ?? component[''] ?? '', own)
  return merge([...pieces, ...(component.extra ?? []).flatMap(part => rich(part, own))])
}

function translated ({ translate, fallback, with: args = [] }, style) {
  const template = GAME_TEXTS[translate] ?? fallback ?? translate
  let next = 0
  return template.split(/(%(?:\d+\$)?s)/).flatMap(part => {
    if (!/^%(?:\d+\$)?s$/.test(part)) return part ? [{ text: part, ...style, game: true }] : []
    const position = /^%(\d+)\$s$/.exec(part)?.[1]
    return rich(args[position ? position - 1 : next++], style)
  })
}

function merge (pieces) {
  const merged = []
  for (const piece of pieces) {
    const last = merged.at(-1)
    const { text, ...style } = piece
    if (last && JSON.stringify({ ...last, text: '' }) === JSON.stringify({ text: '', ...style })) last.text += text
    else merged.push({ text, ...style })
  }
  return merged
}

export const plain = pieces => pieces.map(piece => piece.text).join('')

/** Every slot of the open menu that is not empty. */
export function slots (window) {
  return window.slots.slice(0, window.inventoryStart).flatMap((item, slot) => item ? [describe(item, slot)] : [])
}

function describe (item, slot) {
  const component = type => item.components?.find(candidate => candidate.type === type)?.data
  const lore = component('lore')
  const custom = component('custom_name') ?? component('item_name')
  const enchantments = component('enchantments')?.enchantments ?? []
  const described = {
    slot,
    row: Math.floor(slot / 9) + 1,
    column: slot % 9 + 1,
    item: item.name,
    count: item.count,
    // Without a name of its own an item is called what the game calls it.
    name: custom === undefined ? [{ text: item.displayName, color: 'white', game: true }] : rich(custom),
    lore: lore ? [lore].flat().map(line => rich(line)) : [],
    glint: component('enchantment_glint_override') ?? (enchantments.length > 0 || ALWAYS_GLINTS.has(item.name))
  }
  // A pane without a tooltip is only there for the looks.
  if (component('tooltip_display')?.hideTooltip) Object.assign(described, { name: [], tooltip: false })
  const owner = component('profile')?.name
  if (owner) described.head = owner
  if (enchantments.length) {
    described.lore = [...enchantments.map(({ id, level }) => [{ text: `${enchantmentName(id)} ${level}`, color: 'gray', game: true }]), ...described.lore]
  }
  return described
}

const ENCHANTMENTS = require('minecraft-data')(process.env.E2E_CLIENT_VERSION ?? '1.21.11').enchantments
const enchantmentName = id => ENCHANTMENTS[id]?.displayName ?? `enchantment ${id}`

/** A form (Minecraft calls it a dialog) as it came in its packet. */
export function form (packet) {
  const dialog = nbt.simplify(packet.dialog.data)
  return {
    title: rich(dialog.title),
    text: [dialog.body ?? []].flat().map(part => rich(part.contents)),
    fields: [dialog.inputs ?? []].flat().map(input => ({
      key: input.key,
      type: input.type.replace('minecraft:', ''),
      label: input.label_visible === 0 ? [] : rich(input.label),
      ...(input.initial !== undefined && { initial: input.initial }),
      ...(input.max_length !== undefined && { maxLength: input.max_length }),
      ...(input.multiline && { lines: input.multiline.max_lines }),
      ...(input.start !== undefined && { from: input.start, to: input.end, step: input.step }),
      ...(input.options && {
        options: input.options.map(option => typeof option === 'string'
          ? { text: [{ text: option }] }
          : { text: rich(option.display ?? option.id), ...(option.initial ? { initial: true } : {}) })
      })
    })),
    buttons: [...[dialog.actions ?? []].flat(), dialog.exit_action].filter(Boolean).map(button => rich(button.label))
      .filter((label, index, all) => all.findIndex(other => plain(other) === plain(label)) === index)
  }
}
