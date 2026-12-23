import assert from 'node:assert/strict'
import { rules } from './rules.mjs'

const upper = s => s[0].toUpperCase() + s.slice(1)
const tagValue = s => /^[A-Z]+$/.test(s) ? s : s.replace(/[a-z][A-Z]/g, m => m[0] + '_' + m[1]).toLowerCase()
const args = items => items.length ? '(' + items.join(', ') + ')' : ''
const local = id => id === '\x60type\x60' ? 'tag' : id
const tuple = items => items.length > 12
  ? args([args(items.slice(0, 12)), tuple(items.slice(12))])
  : items.length === 1 ? items[0] : args(items)
const record = (items, pad) => '(\n' + items.map(s => pad + '  ' + s).join(',\n') + '\n' + pad + ')'

function field(decl) {
  const [id, value] = decl.split(': ')
  const [type, fallback] = value.split(' = ')
  const optional = type.startsWith('Option[')
  const base = optional ? type.slice(7, -1) : type
  return { id, type, optional, base, fallback, decl }
}

// These alternatives are shared by all outgoing messages, including inline
// results. Only the wire projection knows which Telegram keys they populate.
function common(owner, fields) {
  const result = []
  if (fields.has('messageThreadId') && fields.has('directMessagesTopicId')) {
    result.push({ decl: 'topic: bot.DeliveryTopic = bot.DeliveryTopic.Default',
      read: { messageThreadId: 'threadId', directMessagesTopicId: 'directId' } })
  }
  for (const { id, base } of fields.values()) {
    if (!/ParseMode$/i.test(id)) continue
    const prefix = id.slice(0, -9)
    const entities = (prefix ? [prefix + 'Entities'] : ['entities', 'captionEntities', 'titleEntities', 'textEntities']).find(k => fields.has(k))
    if (!entities) continue
    // copyMessage can reposition an existing caption without replacing it.
    if (owner !== 'CopyMessageRequest' && entities === 'captionEntities' && fields.has('showCaptionAboveMedia')) {
      result.push({
        decl: 'caption: bot.InputCaption = bot.InputCaption.Omitted',
        read: { caption: 'content', parseMode: 'formatting.parseMode',
          captionEntities: 'formatting.entities', showCaptionAboveMedia: 'above' }
      })
      continue
    }
    const key = prefix || entities.slice(0, -8)
    result.push({
      decl: (key ? key + 'Format' : 'format') + ': bot.TextFormat[' + base + '] = bot.TextFormat.Plain',
      read: { [id]: 'parseMode', [entities]: 'entities' }
    })
  }
  return result
}

function variants(owner, spec, fields, enc) {
  const { name, cases, tag, fallback } = spec
  const label = upper(name)
  const keys = new Set(tag ? [tag] : [])
  const values = Object.entries(cases).map(([variant, tokens]) => {
    const params = []
    const bindings = new Map()
    const bind = (id, pattern, expression) => {
      keys.add(id)
      bindings.set(id, { pattern, expression })
    }
    if (tag) {
      const t = fields.get(tag)
      const value = JSON.stringify(tagValue(variant))
      const code = t.base + '(' + value + ')'
      bind(tag, value, t.optional ? variant === fallback ? 'None' : 'Some(' + code + ')' : code)
    }
    for (const token of tokens.split(' ').filter(Boolean)) {
      const id = token.replace(/[+?-]/g, '')
      const f = fields.get(id)
      assert(f, owner + ': missing field ' + id)
      if (/^[+-]/.test(token)) {
        const flag = String(token.startsWith('+'))
        const value = f.base === 'true' ? '(true: true)' : f.base + '(' + flag + ')'
        bind(id, f.optional ? 'Some(' + flag + ')' : flag, f.base === 'true' ? 'Some[true](true)' : f.optional ? 'Some(' + value + ')' : value)
      } else {
        const opt = token.endsWith('?')
        params.push({ id, decl: opt ? f.decl : id + ': ' + f.base })
        const value = !opt && f.optional ? 'Some(' + id + ')' : id
        bind(id, value, value)
      }
    }
    return { variant, params, bindings }
  })
  const ids = [...keys]
  const enumLines = ['  enum ' + label + ':', ...values.map(({ variant, params }) =>
    '    case ' + variant + (params.length > 4 ? record(params.map(p => p.decl), '    ') : args(params.map(p => p.decl))))]
  const ref = ({ variant, params }) => label + '.' + variant + args(params.map(p => p.id))
  const access = id => {
    const f = fields.get(id)
    const scalar = id === tag || values.some(v => /^(Some\()?(true|false)\)?$/.test(v.bindings.get(id)?.pattern))
    const project = scalar && f.base !== 'true' ? f.optional ? '.map(_.value)' : '.value' : ''
    return 'w.' + id + project
  }
  const decode = [
    '  private def read' + label + '(w: Wire): Either[String, ' + label + '] =',
    '    ' + tuple(ids.map(access)) + ' match',
    ...values.map(v => {
      const pats = ids.map(id => v.bindings.get(id)?.pattern ?? (fields.get(id).fallback === 'Vector.empty' ? 'Vector()' : 'None'))
      return '      case ' + tuple(pats) + ' => Right(' + ref(v) + ')'
    }),
    '      case _ => Left("Invalid ' + owner + '.' + name + ' combination")'
  ]
  // Only derive an encoder when the type is used as input.
  const encode = !enc ? [] : [
    '      val ' + tuple(ids.map(local)) + ' = value.' + name + ' match',
    ...values.map(v => {
      const exprs = ids.map(id => v.bindings.get(id)?.expression ?? fields.get(id).fallback)
      assert(exprs.every(Boolean), 'Missing projection for ' + owner + '.' + v.variant)
      return '        case ' + ref(v) + ' => ' + tuple(exprs)
    })
  ]
  const decl = name + ': ' + owner + '.' + label + (fallback ? ' = ' + owner + '.' + label + '.' + fallback : '')
  return { name, label, decl, ids, enumLines, encode, decode }
}

export function constrained(owner, declarations, instances) {
  const specs = rules[owner] ?? []
  const fields = new Map(declarations.map(d => [field(d).id, field(d)]))
  const shared = common(owner, fields)
  if (!specs.length && !shared.length) return
  const enc = instances.some(line => line.includes('given encoder:'))
  const dec = instances.some(line => line.includes('given decoder:'))
  assert(!dec || !shared.length, 'Shared outgoing fields on incoming model ' + owner)
  const wire = new Map(fields)
  const projections = new Map()

  // Here an empty array can still select the photo variant.
  if (owner === 'PollMedia' || owner === 'ExternalReplyInfo') {
    const photo = field('photo: Option[' + fields.get('photo').type + '] = None')
    fields.set('photo', photo)
    wire.set('photo', photo)
    instances = instances.filter(line => !line.includes('given photoDecoder:'))
  }
  for (const { decl, read } of shared) {
    const extra = field(decl)
    for (const [k, op] of Object.entries(read)) {
      assert(fields.has(k), owner + '.' + k)
      fields.delete(k)
      projections.set(k, { id: extra.id, op })
    }
    fields.set(extra.id, extra)
  }
  const groups = specs.map(spec => variants(owner, spec, fields, enc))
  const locals = new Set(groups.flatMap(g => g.ids))
  for (const id of locals) fields.delete(id)
  for (const g of groups) fields.set(g.name, field(g.decl))
  const model = [...fields.values()].sort((a, b) => !!a.fallback - !!b.fallback)
  const lines = [
    'final case class ' + owner + record(model.map(f => f.decl), ''), '',
    'object ' + owner + ':',
    ...groups.flatMap(g => [...g.enumLines, '']),
    '  private final case class Wire' + record([...wire.values()].filter(f => f.id !== 'attachments')
      .map(f => f.id + ': ' + f.type), '  '), ''
  ]
  if (!enc && !dec) return lines.slice(0, -3)
  if (dec) lines.push(...groups.flatMap(g => [...g.decode, '']))
  const ref = id => locals.has(id) ? local(id) : 'value.' + id
  const split = instances.includes('  given decoder: Decoder[' + owner + '] =')
  if (split) {
    instances = [...instances.map(line => line
      .replace('given decoder: Decoder[' + owner + ']', 'private lazy val wireDecoder: Decoder[Wire]')
      .replace('.into[' + owner + ']', '.into[Wire]')), '  given decoder: Decoder[' + owner + '] =']
  }
  for (const line of instances) {
    if (line.includes('given encoder:')) {
      const exprs = [...wire.keys()].filter(k => k !== 'attachments').map(k => {
        const p = projections.get(k)
        return k + ' = ' + (p ? ref(p.id) + '.' + p.op : ref(k))
      })
      lines.push('  given encoder: Encoder.AsObject[' + owner + '] =',
        '    ConfiguredEncoder.derived[Wire].contramapObject { value =>',
        ...groups.flatMap(g => g.encode),
        '      Wire' + record(exprs, '      '), '    }')
    } else if (line.includes('given decoder:')) {
      lines.push('  given decoder: Decoder[' + owner + '] =',
        '    ' + (split ? 'wireDecoder' : 'ConfiguredDecoder.derived[Wire]') + '.emap { w =>',
        '      for',
        ...groups.map(g => '        ' + g.name + ' <- read' + g.label + '(w)'),
        '      yield ' + owner + record(model.map(f => groups.some(g => g.name === f.id) ? f.id : 'w.' + f.id), '      '),
        '    }')
    } else lines.push(line)
  }
  return lines
}
