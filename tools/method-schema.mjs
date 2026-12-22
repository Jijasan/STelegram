import assert from 'node:assert/strict'

const strip = html => html.replace(/<[^>]+>/g, '').trim()
export const pascal = name => name.split('_').map(s => s[0].toUpperCase() + s.slice(1)).join('')
export const camel = name => name[0].toLowerCase() + name.slice(1).replace(/_([a-zA-Z0-9])/g, (_, c) => c.toUpperCase())

// Reject new wire names that would need a custom Circe mapping.
export function member(key) {
  const name = camel(key)
  assert.equal(name.replace(/[A-Z]/g, c => '_' + c.toLowerCase()), key)
  return name
}

// Keep Telegram's schema names for reachability and translate only model references.
export const botType = type => type.replace(/(?<![.\w])Message\b/g, 'MessageContent')

// Absence can select a default, keep a subscription, indicate unavailable
// answers, or select a different content source. Never erase those distinctions.
const presenceSensitive = new Set([
  'getUpdates.allowed_updates', 'WebhookInfo.allowed_updates',
  'ChatFullInfo.available_reactions', 'Poll.correct_option_ids',
  'sendPoll.correct_option_ids', 'InputRichMessage.blocks'
])

export function emptyVector(owner, key, type, optional) {
  return optional && type.startsWith('Vector[') && !presenceSensitive.has(owner + '.' + key)
}

// A local codec applies to every vector of this element type in the class.
// Check for collisions with required fields whenever the schema changes.
export function vectorCodecs(fields, codec, render = t => t) {
  const vectors = new Map()
  for (const field of fields) {
    if (!field.emptyVector || field.key === 'reaction') continue
    const type = render(field.type)
    if (!vectors.has(type)) vectors.set(type, field.key)
  }
  for (const field of fields) {
    assert(field.emptyVector || !vectors.has(render(field.type)), 'Ambiguous vector codec for ' + field.key)
  }
  return [...vectors].map(([type, key]) =>
    '  private given ' + member(key) + codec + ': ' + codec + '[' + type + '] = stelegram.OptionalVector.' + codec.toLowerCase())
}

// Follow model references through containers, unions and recursive records.
export function reachable(models, types) {
  const seen = new Set()
  function visit(type) {
    for (const name of type.replaceAll(/(?:Vector|Option)\[|\]/g, '').split(' | ')) {
      if (!models.has(name) || seen.has(name)) continue
      seen.add(name)
      const { variants, fields } = models.get(name)
      for (const child of variants ?? fields.map(f => f.type)) visit(child)
    }
  }
  types.forEach(visit)
  return seen
}

function resultType(name, description, models, scalar) {
  if (name === 'getUpdates') return 'Vector[Update]'
  if (/Returns True\b|\bTrue is returned/.test(description)) return 'true'
  if (name === 'getChatMemberCount') return scalar('ChatMemberCount', 'Long')
  if (name === 'exportChatInviteLink') return 'nt.InviteLink'
  if (['getManagedBotToken', 'replaceManagedBotToken'].includes(name)) return 'nt.Token'
  const sentence = description.split(/Returns |On success, /).at(-1).split('.')[0]
  const references = [...sentence.matchAll(/\b[A-Z]\w+\b/g)].map(m => m[0]).filter(t => models.has(t))
  assert.equal(new Set(references).size, 1, name + ': ' + description)
  return sentence.includes('Array of ') ? 'Vector[' + references[0] + ']' : references[0]
}

function fieldType(key, type, models, scalar) {
  if (type.startsWith('Array of ')) {
    const items = type.slice(9).split(/, | and /).map(t => fieldType(key, t, models, scalar))
    return 'Vector[' + items.join(' | ') + ']'
  }
  if (type === 'Integer or String') return 'nt.ChatId | nt.ChatIdString'
  if (type === 'InputFile or String') return 'InputFile | nt.Media'
  if (type.includes(' or ')) return type.split(' or ').map(t => fieldType(key, t, models, scalar)).join(' | ')
  if (models.has(type)) return type
  const base = { Integer: 'Long', String: 'String', Boolean: 'Boolean', Float: 'Double' }[type]
  assert(base, key + ': ' + type)
  const aliases = {
    action: 'ChatAction', result: 'ChatJoinRequestResult', month_count: 'PremiumSubscriptionMonthCount',
    direct_messages_topic_id: 'TopicId', message_effect_id: 'EffectId', video_start_timestamp: 'StartTimestamp',
    message_ids: 'MessageId', added_user_ids: 'UserId', from_chat_id: 'ChatId', sender_chat_id: 'ChatId',
    new_owner_chat_id: 'ChatId', from_story_id: 'StoryId', web_app_url: 'Url',
  }
  const name = key.endsWith('_parse_mode') ? 'ParseMode' : aliases[key] ?? pascal(key)
  return scalar(name, base)
}

// Both generators resolve the same field names. The model generator also
// registers missing method scalars in the shared stelegram.types package.
export function readMethods(html, models, scalars, register) {
  function scalar(name, base) {
    if (scalars.get(name) === base || (base === 'Long' && scalars.get(name) === 'Int')) return 'nt.' + name
    if (scalars.get(name + base) === base) return 'nt.' + name + base
    assert(register, 'Missing ' + name + ' scalar. Regenerate Bot API models first')
    return register(name, base)
  }

  scalar('AttachmentName', 'String')
  scalar('BotMethodName', 'String')
  const methods = new Map()
  const section = html.split('name="available-methods"')[1].split('<h3>')[0]
  const polling = html.match(/<h4><a [^>]+name="getupdates"[\s\S]*?(?=<h4>)/)[0]
  for (const [, name, body] of (polling + section).matchAll(/<h4>.*?<\/a>([a-z]\w*)<\/h4>([\s\S]*?)(?=<h4>|$)/g)) {
    const table = body.match(/<tbody>([\s\S]*?)<\/tbody>/)?.[1] ?? ''
    const fields = [...table.matchAll(/<tr>([\s\S]*?)<\/tr>/g)].map(([, row]) => {
      const cells = [...row.matchAll(/<td>([\s\S]*?)<\/td>/g)].map(m => strip(m[1]))
      assert.equal(cells.length, 4, name)
      const [key, raw, required, description] = cells
      assert(['Yes', 'Optional'].includes(required), name)
      const fixed = raw === 'Integer' && description.match(/must always be (\d+)\b/)?.[1]
      const type = fixed ? fixed + 'L' : fieldType(key, raw, models, scalar)
      const optional = required === 'Optional'
      return { key, type, optional, emptyVector: emptyVector(name, key, type, optional), fixed: Boolean(fixed) }
    })
    assert.equal(fields.length, table.split('<tr>').length - 1, name)
    assert(!methods.has(name), name)
    methods.set(name, { fields, result: resultType(name, strip(body.split('<table')[0]), models, scalar) })
  }
  return methods
}
