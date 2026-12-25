import assert from 'node:assert/strict'
import { family } from './layout.mjs'
import { botType, reachable, vectorCodecs } from './method-schema.mjs'

// Generate only the directions used by the Bot API. In particular, receiving a
// token in a response does not imply it should have a JSON encoder.
export function botCodecs(models, methods) {

  // Companion signatures are resolved before the bot package exports are available.
  const qualified = name => 'stelegram.bot.' + family(name) + '.' + name
  const vectorType = type => type.replace(/Vector\[(\w+)\]/, (_, name) => 'Vector[' + qualified(name) + ']')
  const all = [...methods.values()]
  const requests = all.flatMap(m => m.fields.map(f => f.type))
  const responses = all.map(m => m.result)
  const inputs = reachable(models, requests)
  const outputs = reachable(models, responses)

  function scalars(names, roots) {
    const fields = [...names].flatMap(n => models.get(n).fields.map(f => f.type))
    return new Set([...roots, ...fields].flatMap(t => t.match(/nt\.\w+/g) ?? []))
  }
  const written = scalars(inputs, requests)
  const read = scalars(outputs, responses)

  // Transparent union aliases have no implicit scope of their own. Expose a
  // named union's givens through one variant. RichText already owns Plain and
  // Sequence, so its object participates in implicit search directly.
  const exports = new Map()
  for (const [name, { variants }] of models) {
    if (!variants || name === 'RichText') continue
    const first = variants[0]
    const prefix = name[0].toLowerCase() + name.slice(1)
    const lines = exports.get(first) ?? []
    if (inputs.has(name)) lines.push('  export ' + qualified(name) + '.{encoder as ' + prefix + 'Encoder}')
    if (outputs.has(name)) lines.push('  export ' + qualified(name) + '.{decoder as ' + prefix + 'Decoder}')
    exports.set(first, lines)
  }

  // Inline unions have no named companion. Put their encoders on a variant,
  // once per distinct set of alternatives, even when many requests reuse it.
  const inline = new Map()
  for (const owner of [...all, ...[...inputs].map(n => models.get(n))]) {
    for (const { key, type } of owner.fields) {
      const union = type.replaceAll(/(?:Vector|Option)\[|\]/g, '')
      if (!union.includes(' | ') || union.includes('nt.') || inline.has(union)) continue
      const variants = union.split(' | ')
      assert(variants.every(v => models.has(v)), union)
      const label = key.replace(/_(\w)/g, (_, c) => c.toUpperCase()) + 'Encoder'
      inline.set(union, { label, variants })
    }
  }

  function scalar(name, base) {
    const lines = []

    // Inside the holder the opaque type and its representation are identical.
    // Use the primitive instance directly to avoid recursively summoning itself.
    if (written.has('nt.' + name)) lines.push('    given encoder: Encoder[' + name + '] = Encoder.encode' + base)
    if (read.has('nt.' + name)) lines.push('    given decoder: Decoder[' + name + '] = Decoder.decode' + base)
    if (name === 'AttachmentName') lines.push('    given keyEncoder: KeyEncoder[AttachmentName] = KeyEncoder.instance(identity)')
    if (name === 'ChatId') lines.push(
      '    given chatIdOrUsername: Encoder[ChatId | ChatIdString] = Encoder.instance {',
      '      case id: Long => Encoder.encodeLong(id)',
      '      case username => Encoder.encodeString(username.toString)',
      '    }')
    return lines
  }

  function model(name) {
    const { variants, fields, message } = models.get(name)
    const lines = [...(exports.get(name) ?? [])]
    if (lines.length) lines.push('')
    if (message) return [...lines, ...message.decoder]
    if (name === 'InputFile') {
      lines.push('',
        '  // Uploaded bytes travel as multipart parts, never as JSON fields.',
        '  given encoder: Encoder[InputFile] = Encoder.instance(_ => Json.Null)',
        '  given fileOrReference: Encoder[InputFile | nt.Media] = Encoder.instance {',
        '    case reference: String => Encoder.encodeString(reference)',
        '    case _ => Json.Null',
        '  }')
    } else if (inputs.has(name)) {
      lines.push(...vectorCodecs(fields, 'Encoder', vectorType))
      if (variants) lines.push(...unionEncoder('encoder', name, variants))
      else lines.push('  given encoder: Encoder.AsObject[' + name + '] = ConfiguredEncoder.derived')
    }
    if (outputs.has(name)) {
      lines.push(...vectorCodecs(fields, 'Decoder', vectorType))
      if (variants) lines.push(...(inputs.has(name) ? [''] : []), ...unionDecoder(models, name, variants))
      else if (fields.length > 40) lines.push(...largeDecoder(name, fields))
      else lines.push('  given decoder: Decoder[' + name + '] = ConfiguredDecoder.derived')
    }
    for (const { label, variants } of inline.values()) {
      if (variants[0] !== name) continue
      const types = variants.map(qualified)
      lines.push('', ...unionEncoder(label, types.join(' | '), types))
    }
    return lines
  }
  return { model, scalar }
}

export function codecImports(lines) {
  const code = lines.join('\n')
  const names = [...new Set(code.match(/\b(?:Decoder|DecodingFailure|Encoder|HCursor|Json|KeyEncoder)\b/g) ?? [])].sort()
  return [
    ...(code.includes('.mapN') ? ['import cats.syntax.all.*'] : []),
    ...(names.length ? ['import io.circe.' + (names.length > 3 ? '*' : names.length === 1 ? names[0] : '{' + names.join(', ') + '}')] : []),
    ...(code.includes('ConfiguredDecoder.') ? ['import io.circe.derivation.ConfiguredDecoder'] : []),
    ...(code.includes('ConfiguredEncoder.') ? ['import io.circe.derivation.ConfiguredEncoder'] : []),
    ...(code.includes('Configured') ? ['import stelegram.TelegramJson.given'] : []),
    ...(code.includes('.asJson') ? ['import io.circe.syntax.*'] : []),
    ...(code.includes('.into[') ? ['import io.scalaland.chimney.dsl.*'] : [])
  ]
}

function unionEncoder(label, type, variants) {
  return [
    '  given ' + label + ': Encoder[' + type + '] = Encoder.instance {',
    ...variants.map(v => {
      if (v === 'RichText.Plain') return '    case Plain(text) => text.asJson'
      if (v === 'RichText.Sequence') return '    case Sequence(items) => Encoder.encodeVector(using encoder)(items)'
      return '    case item: ' + v + ' => item.asJson'
    }),
    '  }'
  ]
}

function unionDecoder(models, name, variants) {
  const head = '  given decoder: Decoder[' + name + '] = Decoder.instance { c =>'
  if (name === 'MaybeInaccessibleMessage') return [
    head,
    '    c.get[Long]("date").flatMap {',
    '      case 0 => c.as[InaccessibleMessage]',
    '      case _ => c.as[MessageContent]',
    '    }',
    '  }'
  ]
  const cases = variants.filter(v => !v.includes('.')).map(v => {
    const field = models.get(v).fields.find(f => f.type.startsWith('"'))
    assert(field, v)
    return { ...field, variant: v }
  })
  const key = cases[0].key
  assert(cases.every(c => c.key === key))
  assert.equal(new Set(cases.map(c => c.type)).size, cases.length)
  const lines = [
    '    c.get[String](' + JSON.stringify(key) + ').flatMap {',
    ...cases.map(c => '      case ' + c.type + ' => c.as[' + c.variant + ']'),
    '      case _ => Left(DecodingFailure("Unknown ' + name + ' ' + key + '", c.history))',
    '    }'
  ]
  if (name !== 'RichText') return [head, ...lines, '  }']
  return [
    head,
    '    if c.value.isString then c.as[nt.Text].map(Plain(_))',
    '    else if c.value.isArray then Decoder.decodeVector(using decoder)(c).map(Sequence(_))',
    '    else', ...lines.map(l => '  ' + l), '  }'
  ]
}

// Keep derivation within compiler recursion limits for large records.
function largeDecoder(name, fields) {
  const labels = {
    ChatFullInfo: ['Profile', 'Settings']
  }[name] ?? []
  const parts = []
  for (let i = 0; i < fields.length; i += 32) {
    const type = labels[parts.length] ?? 'Part' + parts.length
    parts.push({ type, local: type[0].toLowerCase() + type.slice(1), fields: fields.slice(i, i + 32) })
  }
  return [
    ...parts.flatMap(p => [
      '  private final case class ' + p.type + '(',
      '    ' + p.fields.map(f => f.id + ': ' + botType(f.type)).join(',\n    '),
      '  )', ''
    ]),
    '  given decoder: Decoder[' + botType(name) + '] =',
    '    (',
    '      ' + parts.map(p => 'ConfiguredDecoder.derived[' + p.type + ']: Decoder[' + p.type + ']').join(',\n      '),
    '    ).mapN { (' + parts.map(p => p.local).join(', ') + ') =>',
    '      ' + parts[0].local + '.into[' + botType(name) + ']',
    ...parts.slice(1).map(p => '        .withFallback(' + p.local + ')'),
    '        .transform',
    '    }'
  ]
}
