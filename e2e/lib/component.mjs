// Plain text of a Minecraft text component, in any of the shapes the client library hands it out:
// a JSON string, the parsed JSON, or NBT with its type information.

import nbt from 'prismarine-nbt'

/** The part of a text with `expected` in it that does something when it is clicked: {action, ...}, or undefined. */
export function clickIn (component, matches) {
  if (component === null || typeof component !== 'object') return undefined
  const parts = Array.isArray(component) ? component : [...(component.extra ?? []), ...(component.with ?? [])]
  for (const part of parts) {
    const found = clickIn(part, matches)
    if (found) return found
  }
  const click = component.click_event ?? component.clickEvent
  return click && matches(plainText(component)) ? click : undefined
}

export function plainText (component) {
  if (component === null || component === undefined) return ''
  if (Buffer.isBuffer(component)) return component.toString('utf8')
  if (typeof component === 'string') {
    if (!/^\s*[[{"]/.test(component)) return component
    try {
      return plainText(JSON.parse(component))
    } catch {
      return component
    }
  }
  if (typeof component !== 'object') return String(component)
  if (Array.isArray(component)) return component.map(plainText).join('')
  if (typeof component.type === 'string' && 'value' in component) return plainText(nbt.simplify(component))
  let text = component.text ?? component[''] ?? ''
  if (component.translate) {
    text = component.fallback ?? component.translate
    const args = (component.with ?? []).map(plainText)
    if (args.length) text += `[${args.join(', ')}]`
  }
  return `${text}${(component.extra ?? []).map(plainText).join('')}`
}
