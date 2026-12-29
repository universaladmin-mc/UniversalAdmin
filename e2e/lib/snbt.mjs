// The text form of the game's data ("{id: "minecraft:stone", count: 3b}") as plain objects. The order inside
// a compound means nothing and changes when an item is saved and read again - in an object it does not count.

/** Numbers stay text with their type ("3b", "0.5f"), so 1b and 1 are different here as well. */
export function parseSnbt (text) {
  let at = 0
  const value = read()
  skip()
  if (at !== text.length) fail('the end')
  return value

  function read () {
    skip()
    switch (text[at]) {
      case '{': return compound()
      case '[': return list()
      case '"': case "'": return quoted()
      default: return word()
    }
  }

  function compound () {
    const entries = {}
    at++
    for (skip(); text[at] !== '}'; skip()) {
      const key = /["']/.test(text[at]) ? quoted() : word()
      skip()
      expect(':')
      entries[key] = read()
      skip()
      if (text[at] !== '}') expect(',')
    }
    at++
    return entries
  }

  function list () {
    const items = []
    at++
    // [I; 1, 2] is an array of a number type.
    const typed = /^\s*([BIL]);/.exec(text.slice(at, at + 10))
    if (typed) at += typed[0].length
    for (skip(); text[at] !== ']'; skip()) {
      items.push(read())
      skip()
      if (text[at] !== ']') expect(',')
    }
    at++
    return items
  }

  function quoted () {
    const quote = text[at++]
    let content = ''
    while (text[at] !== quote) {
      if (at >= text.length) fail(quote)
      if (text[at] === '\\') at++
      content += text[at++]
    }
    at++
    return content
  }

  function word () {
    const found = /^[^\s,:{}[\]"']+/.exec(text.slice(at, at + 200))
    if (!found) fail('a value')
    at += found[0].length
    return found[0]
  }

  function skip () { while (/\s/.test(text[at] ?? '')) at++ }

  function expect (character) {
    if (text[at] !== character) fail(character)
    at++
  }

  function fail (wanted) { throw new Error(`Expected ${wanted} at ${at}: ${text.slice(Math.max(0, at - 30), at + 30)}`) }
}
