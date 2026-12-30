// What only shows when a scenario gets there, found without playing it: names that are nowhere defined, imports that the
// other file does not export, and texts that are not in the language file. For check.mjs.

import { createRequire } from 'node:module'

/** The parser inside Node, which it reads the input of its own console with: only there with --expose-internals. */
const { parse } = parser()

function parser () {
  try {
    return createRequire(import.meta.url)('internal/deps/acorn/acorn/dist/acorn')
  } catch (cause) {
    throw new Error('Start this with "npm --prefix e2e run check". If it says the same there, this Node has no acorn inside any more: ' +
      'then it has to become a dependency.', { cause })
  }
}

/** Who gives a text by its key, and in which language. */
const LANGUAGES = { t: 'en_US', de: 'de_DE' }

const FUNCTIONS = new Set(['FunctionDeclaration', 'FunctionExpression', 'ArrowFunctionExpression'])
const LOOPS = new Set(['ForStatement', 'ForInStatement', 'ForOfStatement'])

/**
 * @param {string} code of a module
 * @param {(locale: string) => Map<string, unknown>} around.texts by key
 * @param {(file: string) => Set<string> | null} around.exported what a file, named as in the import, exports; null if it
 *        is none of ours
 * @returns {{line: number, text: string}[]}
 */
export function problems (code, { texts, exported }) {
  let program
  try {
    program = read(code)
  } catch (error) {
    return [{ line: error.loc?.line ?? 1, text: error.message }]
  }
  const found = []
  const say = (node, text) => found.push({ line: node.loc.start.line, text })
  const constants = constantsOf(program)
  undefinedNames(program, node => say(node, `${node.name} is not defined`))
  for (const node of nodes(program)) {
    if (/^(Import|ExportNamed)Declaration$/.test(node.type) && node.source) {
      const names = exported(node.source.value)
      for (const { imported, local } of node.specifiers) {
        const wanted = node.type === 'ImportDeclaration' ? imported : local
        if (names && wanted && !names.has(wanted.name)) say(node, `${node.source.value} does not export ${wanted.name}`)
      }
    }
    if (node.type === 'CallExpression' && Object.hasOwn(LANGUAGES, node.callee.name ?? '')) {
      const keys = texts(LANGUAGES[node.callee.name])
      for (const { key, exact } of keysIn(node.arguments[0], constants)) {
        const pattern = new RegExp(`^${key.split('*').map(part => RegExp.escape?.(part) ?? part.replace(/[.\\+?^${}()|[\]]/g, '\\$&')).join('.+')}$`)
        if (!(exact ? keys.has(key) : keys.keys().some(name => pattern.test(name)))) say(node, `there is no text ${key}`)
      }
    }
  }
  return found.sort((a, b) => a.line - b.line)
}

/** The names a module exports. */
export function exportsOf (code) {
  return new Set(read(code).body.flatMap(node => {
    if (node.type === 'ExportDefaultDeclaration') return ['default']
    if (node.type === 'ExportAllDeclaration') return [node.exported?.name].filter(Boolean)
    if (node.type !== 'ExportNamedDeclaration') return []
    return [...node.specifiers.map(({ exported }) => exported.name), ...(node.declaration ? declared([node.declaration]) : [])]
  }))
}

function read (code) { return parse(code, { ecmaVersion: 'latest', sourceType: 'module', locations: true, allowHashBang: true }) }

/** The texts with a name, such as const RESTART = 'schedule.restart' - unless the name is something else in another place. */
function constantsOf (program) {
  const names = [...nodes(program)].flatMap(node => [...scopeOf(node) ?? []])
  return new Map([...nodes(program)]
    .filter(({ type, id, init }) => type === 'VariableDeclarator' && typeof init?.value === 'string' && names.filter(name => name === id.name).length === 1)
    .map(({ id, init }) => [id.name, init.value]))
}

/** The keys an argument stands for, as far as it says: * for the parts that depend on what happens. */
function keysIn (node, constants) {
  if (node?.type === 'ConditionalExpression') return [...keysIn(node.consequent, constants), ...keysIn(node.alternate, constants)]
  if (typeof node?.value === 'string') return [{ key: node.value, exact: true }]
  if (node?.type !== 'TemplateLiteral') return []
  const known = node.expressions.map(({ name }) => constants.get(name))
  return [{ key: node.quasis.map(({ value }, i) => value.cooked + (i < known.length ? known[i] ?? '*' : '')).join(''), exact: known.every(value => value !== undefined) }]
}

const isNode = value => typeof value?.type === 'string'
const children = node => Object.values(node).flat().filter(isNode)

function * nodes (node) {
  yield node
  for (const child of children(node)) yield * nodes(child)
}

/** Calls `report` with every identifier that no scope around it defines, nor Node itself. */
function undefinedNames (program, report) {
  visit(program, [new Set(Object.getOwnPropertyNames(globalThis))])

  function visit (node, scopes) {
    if (node.type === 'Identifier') {
      if (!scopes.some(scope => scope.has(node.name))) report(node)
      return
    }
    const own = scopeOf(node)
    if (own) scopes = [...scopes, own]
    for (const child of children(node)) if (!isLabel(node, child)) visit(child, scopes)
  }
}

/** Whether `child` is only a name for something: the property in a.b, the key in { key: value }, what a file exports it as. */
function isLabel (node, child) {
  switch (node.type) {
    case 'MemberExpression': return child === node.property && !node.computed
    case 'Property': case 'MethodDefinition': case 'PropertyDefinition': return child === node.key && !node.computed && !(node.shorthand && child === node.value)
    case 'ImportSpecifier': return child === node.imported
    case 'ExportNamedDeclaration': return Boolean(node.source)
    case 'ExportSpecifier': return child === node.exported
    case 'ExportAllDeclaration': case 'MetaProperty': return true
    case 'LabeledStatement': case 'BreakStatement': case 'ContinueStatement': return child === node.label
    case 'UnaryExpression': return node.operator === 'typeof' && child.type === 'Identifier'
    default: return false
  }
}

/** The names that `node` defines for everything inside, or null. */
function scopeOf (node) {
  if (FUNCTIONS.has(node.type)) {
    const names = [...node.params.flatMap(namesIn), ...hoisted(node.body)]
    if (node.type !== 'ArrowFunctionExpression') names.push('arguments')
    if (node.id) names.push(node.id.name)
    return new Set(names)
  }
  if (node.type === 'Program') return new Set([...declared(node.body), ...hoisted(node)])
  if (node.type === 'BlockStatement' || node.type === 'StaticBlock') return new Set(declared(node.body))
  if (node.type === 'SwitchStatement') return new Set(node.cases.flatMap(({ consequent }) => declared(consequent)))
  if (LOOPS.has(node.type)) return new Set(declared([node.init ?? node.left].filter(Boolean)))
  if (node.type === 'CatchClause') return new Set(node.param ? namesIn(node.param) : [])
  if (node.type === 'ClassExpression' && node.id) return new Set([node.id.name])
  return null
}

function declared (statements) {
  return statements.flatMap(node => {
    if (node.type.startsWith('Export')) return isNode(node.declaration) ? declared([node.declaration]) : []
    if (node.type === 'ImportDeclaration') return node.specifiers.map(({ local }) => local.name)
    if (node.type === 'VariableDeclaration') return node.declarations.flatMap(({ id }) => namesIn(id))
    return /^(Function|Class)Declaration$/.test(node.type) && node.id ? [node.id.name] : []
  })
}

/** What var defines somewhere inside, but not in another function. */
function hoisted (node) {
  if (FUNCTIONS.has(node.type)) return []
  const own = node.type === 'VariableDeclaration' && node.kind === 'var' ? declared([node]) : []
  return [...own, ...children(node).flatMap(hoisted)]
}

/** The names a pattern such as { a, b: [c = 1, ...d] } defines. */
function namesIn (pattern) {
  switch (pattern?.type) {
    case 'Identifier': return [pattern.name]
    case 'ObjectPattern': return pattern.properties.flatMap(property => namesIn(property.value ?? property.argument))
    case 'ArrayPattern': return pattern.elements.flatMap(namesIn)
    case 'AssignmentPattern': return namesIn(pattern.left)
    case 'RestElement': return namesIn(pattern.argument)
    default: return []
  }
}
