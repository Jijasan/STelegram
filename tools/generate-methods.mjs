// Generate the Available methods section plus the polling endpoint.
// Read the checked-in Scala ADTs to keep the generated wire codecs in sync.
import assert from 'node:assert/strict'
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'

const html = readFileSync('target/api.html', 'utf8')
const version = html.match(/Bot API \d+\.\d+/)[0]
const root = 'bot/src/main/scala/stelegram'
const output = 'api/src/main/scala/stelegram/api'
const check = process.argv.includes('--check')
const generated = new Map()
const strip = html => html.replace(/<[^>]+>/g, '').trim()
const pascal = name => name.split('_').map(s => s[0].toUpperCase() + s.slice(1)).join('')
const ident = key => ['type', 'inline', 'match', 'export', 'given'].includes(key) ? '\x60' + key + '\x60' : key
const q = JSON.stringify

function scalaSources(pkg, parse) {
  return new Map(readdirSync(root + '/' + pkg).filter(f => f.endsWith('.scala')).map(f => {
    const source = readFileSync(root + '/' + pkg + '/' + f, 'utf8').replaceAll('\r', '')
    return [f.slice(0, -6), parse(source)]
  }))
}

const scalars = scalaSources('types', s => s.match(/opaque type \w+ = ([^\n]+)/)[1])
const models = scalaSources('bot', s => {
  assert(s.includes(version), 'Regenerate Bot API models first')
  const union = s.match(/type \w+ =\n  ([^]*?)(?=\n\n|\n$)/)
  if (union) return { variants: union[1].split(' |\n  ') }
  const fields = [...s.matchAll(/^  \x60?(\w+)\x60?: ([^,\n]+?)(?: = .*?)?,?$/gm)]
    .map(([, key, type]) => ({ key, type }))
  assert(fields.length || s.includes('()') || s.includes('class InputFile('), s)
  return { fields }
})

// Group by capability. The exact-set check below catches missing or duplicate methods.
const groups = {
  Updates: 'getUpdates',
  Session: 'getMe logOut close',
  Text: 'sendMessage',
  Forwarding: 'forwardMessage forwardMessages copyMessage copyMessages',
  Media: 'sendPhoto sendLivePhoto sendAudio sendDocument sendVideo sendAnimation sendVoice sendVideoNote sendPaidMedia sendMediaGroup',
  Widgets: 'sendWidget sendSharedWidget answerWidgetQuery',
  Location: 'sendLocation sendVenue sendContact',
  Interactive: 'sendPoll sendChecklist sendDice',
  ChatActions: 'sendMessageDraft sendChatAction setMessageReaction',
  Users: 'getUserProfilePhotos getUserProfileAudios setUserEmojiStatus getUserChatBoosts getUserPersonalChatMessages',
  Files: 'getFile',
  Moderation: 'banChatMember unbanChatMember restrictChatMember promoteChatMember setChatAdministratorCustomTitle setChatMemberTag banChatSenderChat unbanChatSenderChat setChatPermissions',
  Invites: 'exportChatInviteLink createChatInviteLink editChatInviteLink createChatSubscriptionInviteLink editChatSubscriptionInviteLink revokeChatInviteLink',
  JoinRequests: 'approveChatJoinRequest declineChatJoinRequest answerChatJoinRequestQuery sendChatJoinRequestWebApp',
  Chats: 'setChatPhoto deleteChatPhoto setChatTitle setChatDescription leaveChat getChat getChatShareThemeBackdrops setChatStickerSet deleteChatStickerSet',
  PinnedMessages: 'pinChatMessage unpinChatMessage unpinAllChatMessages',
  Members: 'getChatAdministrators getChatMemberCount getChatMember',
  ForumTopics: 'getForumTopicIconStickers createForumTopic editForumTopic closeForumTopic reopenForumTopic deleteForumTopic unpinAllForumTopicMessages editGeneralForumTopic closeGeneralForumTopic reopenGeneralForumTopic hideGeneralForumTopic unhideGeneralForumTopic unpinAllGeneralForumTopicMessages',
  Queries: 'answerCallbackQuery answerGuestQuery',
  ManagedBots: 'getManagedBotToken replaceManagedBotToken getManagedBotAccessSettings setManagedBotAccessSettings',
  BotProfile: 'setMySettings setMyName getMyName setMyDescription getMyDescription setMyShortDescription getMyShortDescription setMyProfilePhoto removeMyProfilePhoto',
  Commands: 'setMyCommands deleteMyCommands getMyCommands setChatMenuButton getChatMenuButton',
  DefaultRights: 'setMyDefaultAdministratorRights getMyDefaultAdministratorRights',
  Gifts: 'getAvailableGifts sendGift giftPremiumSubscription getUserGifts getChatGifts getUniqueGift',
  Verification: 'verifyUser verifyChat removeUserVerification removeChatVerification',
  Business: 'getBusinessConnection readBusinessMessage deleteBusinessMessages setBusinessAccountName setBusinessAccountUsername setBusinessAccountBio setBusinessAccountProfilePhoto removeBusinessAccountProfilePhoto setBusinessAccountGiftSettings',
  BusinessAssets: 'getBusinessAccountStarBalance transferBusinessAccountStars getBusinessAccountGifts convertGiftToStars upgradeGift transferGift deleteBusinessAccountGift',
  Stories: 'postStory repostStory editStory deleteStory',
  WebApps: 'answerWebAppQuery savePreparedInlineMessage savePreparedKeyboardButton'
}

function resultType(name, description) {
  if (name === 'getUpdates') return 'Vector[Update]'
  if (/\bTrue\b/.test(description)) return 'Boolean'
  if (name === 'getChatMemberCount') return 'Long'
  if (name === 'exportChatInviteLink') return 'nt.InviteLink'
  if (['getManagedBotToken', 'replaceManagedBotToken'].includes(name)) return 'nt.Token'
  const sentence = description.split(/Returns |On success, /).at(-1).split('.')[0]
  const references = [...sentence.matchAll(/\b[A-Z]\w+\b/g)].map(m => m[0]).filter(t => models.has(t))
  assert.equal(new Set(references).size, 1, name + ': ' + description)
  return sentence.includes('Array of ') ? 'Vector[' + references[0] + ']' : references[0]
}

function fieldType(key, type) {
  if (type.startsWith('Array of ')) {
    const items = type.slice(9).split(/, | and /).map(t => fieldType(key, t))
    return 'Vector[' + items.join(' | ') + ']'
  }
  if (type === 'Integer or String') return 'nt.ChatId | nt.ChatIdString'
  if (type === 'InputFile or String') return 'InputFile | String'
  if (type.includes(' or ')) return type.split(' or ').map(t => fieldType(key, t)).join(' | ')
  if (models.has(type)) return type
  const base = { Integer: 'Long', String: 'String', Boolean: 'Boolean', Float: 'Double' }[type]
  assert(base, key + ': ' + type)
  const aliases = {
    direct_messages_topic_id: 'TopicId', message_effect_id: 'EffectId', video_start_timestamp: 'StartTimestamp',
    message_ids: 'MessageId', added_user_ids: 'UserId', from_chat_id: 'ChatId', sender_chat_id: 'ChatId',
    new_owner_chat_id: 'ChatId', from_story_id: 'StoryId', web_app_url: 'Url',
  }
  const name = key.endsWith('_parse_mode') ? 'ParseMode' : aliases[key] ?? pascal(key)
  if (scalars.get(name) === base || (base === 'Long' && scalars.get(name) === 'Int')) return 'nt.' + name
  if (scalars.get(name + base) === base) return 'nt.' + name + base
  return base
}

const methods = new Map()
const section = html.split('name="available-methods"')[1].split('<h3>')[0]
const polling = html.match(/<h4><a [^>]+name="getupdates"[\s\S]*?(?=<h4>)/)[0]
for (const [, name, body] of (polling + section).matchAll(/<h4>.*?<\/a>([a-z]\w*)<\/h4>([\s\S]*?)(?=<h4>|$)/g)) {
  const table = body.match(/<tbody>([\s\S]*?)<\/tbody>/)?.[1] ?? ''
  const fields = [...table.matchAll(/<tr>([\s\S]*?)<\/tr>/g)].map(([, row]) => {
    const cells = [...row.matchAll(/<td>([\s\S]*?)<\/td>/g)].map(m => strip(m[1]))
    assert.equal(cells.length, 4, name)
    const [key, raw, required] = cells
    assert(['Yes', 'Optional'].includes(required), name)
    return { key, type: fieldType(key, raw), optional: required === 'Optional' }
  })
  assert.equal(fields.length, table.split('<tr>').length - 1, name)
  assert(!methods.has(name), name)
  methods.set(name, { fields, result: resultType(name, strip(body.split('<table')[0])) })
}
assert.deepEqual([...methods.keys()].sort(), Object.values(groups).flatMap(s => s.split(' ')).sort())


const scalar = t => t.startsWith('nt.') ? scalars.get(t.slice(3)) : t
const scala = t => t.replace(/(?<![.\w])\w+/g, n => models.has(n) ? 'bot.' + n : n)
const named = t => t.split(' | ').filter(v => models.has(v))
const unbox = t => t.replaceAll(/(?:Vector|Option)\[|\]/g, '')

function reachable(types) {
  const seen = new Set()
  function visit(type) {
    for (const name of named(unbox(type))) {
      if (seen.has(name)) continue
      seen.add(name)
      const { variants, fields } = models.get(name)
      for (const child of variants ?? fields.map(f => f.type)) visit(child)
    }
  }
  types.forEach(visit)
  return [...seen].sort()
}
const all = [...methods.values()]
const inputs = reachable(all.flatMap(m => m.fields.map(f => f.type))).filter(t => t !== 'InputFile')
const outputs = reachable(all.map(m => m.result))
const fileModels = new Set([...html.matchAll(/<h4>.*?<\/a>([A-Z]\w*)<\/h4>([\s\S]*?)(?=<h[34]>)/g)]
  .filter(([, , body]) => body.includes('attach://')).map(([, name]) => name))

function emit(file, lines) {
  const source = ['// Generated by tools/generate-methods.mjs. Do not edit.',
    '// https://core.telegram.org/bots/api#available-methods — ' + version,
    'package stelegram.api', '', ...lines, ''].join('\n')
  generated.set(output + '/' + file + '.scala', source)
}


// Explicit decoders avoid deriving recursive Scala unions or guessing an alternative
// from whichever record happens to have the fewest required fields.
function decoder(t) {
  if (t.startsWith('Option[')) return 'Decoder.decodeOption(using ' + decoder(t.slice(7, -1)) + ')'
  if (t.startsWith('Vector[')) return 'Decoder.decodeVector(using ' + decoder(t.slice(7, -1)) + ')'
  if (models.has(t)) return 'Read.' + t
  if (t.startsWith('"')) return 'tag(' + t + ')'
  if (t === 'true') return 'flag'
  assert(['Long', 'Boolean', 'String', 'Double'].includes(scalar(t)), t)
  return 'Decoder.decode' + scalar(t) + (t.startsWith('nt.') ? '.map(' + t + '(_))' : '')
}

function unionDecoder(name, variants) {
  if (name === 'MaybeInaccessibleMessage') return [
    '    c.get[Long]("date").flatMap {',
    '      case 0 => Read.InaccessibleMessage(c)',
    '      case _ => Read.Message(c)',
    '    }'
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
    '    c.get[String](' + q(key) + ').flatMap {',
    ...cases.map(c => '      case ' + c.type + ' => Read.' + c.variant + '(c)'),
    '      case _ => Left(DecodingFailure("Unknown ' + name + ' ' + key + '", c.history))',
    '    }'
  ]
  if (name !== 'RichText') return lines
  return [
    '    if c.value.isString then c.as[String].map(s => bot.RichText.Plain(nt.Text(s)))',
    '    else if c.value.isArray then Decoder.decodeVector(using Read.RichText)(c).map(bot.RichText.Sequence(_))',
    '    else', ...lines.map(l => '  ' + l)
  ]
}

function recordDecoder(name, fields) {
  if (!fields.length) return ['    c.as[JsonObject].map(_ => bot.' + name + '())']
  const reads = fields.map(f => 'c.get(' + q(f.key) + ')(using ' + decoder(f.type) + ')')
  const lines = ['    for']
  const args = []
  // Bound tuple sizes and closure nesting for Message and other large products.
  if (fields.length <= 14) {
    fields.forEach((f, i) => {
      const local = f.key === 'bot' ? 'botUser' : ident(f.key)
      lines.push('      ' + local + ' <- ' + reads[i])
      args.push(local)
    })
  } else {
    for (let i = 0; i < fields.length; i += 12) {
      const group = 'part' + (i / 12)
      const block = reads.slice(i, i + 12)
      if (block.length === 1) lines.push('      ' + group + ' <- ' + block[0])
      else lines.push('      ' + group + ' <- (', '        ' + block.join(',\n        '), '      ).tupled')
      block.forEach((_, j) => {
        // Tuple inference widens validated singletons to Boolean or String.
        const type = fields[i + j].type
        args.push(type === 'true' || type.startsWith('"') ? type : group + (block.length === 1 ? '' : '._' + (j + 1)))
      })
    }
  }
  const ctor = '    yield bot.' + name + '('
  if (ctor.length + args.join(', ').length < 115) lines.push(ctor + args.join(', ') + ')')
  else lines.push(ctor, '      ' + fields.map((f, i) => ident(f.key) + ' = ' + args[i]).join(',\n      '), '    )')
  return lines
}

emit('Read', [
  'import cats.syntax.all.*', 'import io.circe.{Decoder, DecodingFailure, JsonObject}',
  'import stelegram.{bot, types as nt}', '',
  'private[api] object Read:',
  '  private def tag[A <: String & Singleton](expected: A): Decoder[A] =',
  '    Decoder.decodeString.ensure(_ == expected, s"Expected $expected").map(_ => expected)',
  '  private val flag: Decoder[true] = Decoder.decodeBoolean.ensure(identity, "Expected true").map(_ => true)',
  ...outputs.flatMap(name => {
    const { variants, fields } = models.get(name)
    return ['', '  lazy val ' + name + ': Decoder[bot.' + name + '] = Decoder.instance { c =>',
      ...(variants ? unionDecoder(name, variants) : recordDecoder(name, fields)), '  }']
  })
])


function encode(t, value, depth = 0) {
  const x = 'v' + depth
  if (t.startsWith('Option[')) return value + '.fold(Json.Null)(' + x + ' => ' + encode(t.slice(7, -1), x, depth + 1) + ')'
  if (t.startsWith('Vector[')) return 'Json.fromValues(' + value + '.map(' + x + ' => ' + encode(t.slice(7, -1), x, depth + 1) + '))'
  if (t === 'nt.ChatId | nt.ChatIdString') return 'Write.chatId(' + value + ')'
  if (t === 'InputFile | String') return 'Write.fileReference(' + value + ')'
  if (t.includes(' | ')) {
    const variants = t.split(' | ')
    assert(variants.every(v => models.has(v)))
    return '(' + value + ' match {\n' + variants.map(v => '          case item: bot.' + v + ' => Write.' + v + '(item)').join('\n') + '\n        })'
  }
  if (models.has(t)) return 'Write.' + t + '(' + value + ')'
  if (t.startsWith('"')) return 'Json.fromString(' + value + ')'
  if (t === 'true') return 'Json.True'
  const primitive = scalar(t)
  assert(['Long', 'Int', 'Boolean', 'Double', 'String'].includes(primitive), t)
  const from = primitive === 'Double' ? 'DoubleOrNull' : primitive
  return 'Json.from' + from + '(' + value + (t.startsWith('nt.') ? '.value' : '') + ')'
}

function recordFields(fields, variable) {
  return fields.map(({ key, type, optional }) => {
    const t = optional ? 'Option[' + type + ']' : type
    return q(key) + ' -> ' + encode(t, variable + '.' + ident(key))
  })
}

emit('Write', [
  'import io.circe.Json', 'import stelegram.{bot, types as nt}', '',
  'private[api] object Write:',
  '  def chatId(id: nt.ChatId | nt.ChatIdString): Json = id match',
  '    case number: Long => Json.fromLong(number)',
  '    case username => Json.fromString(username.toString)', '',
  '  def fileReference(input: bot.InputFile | String): Json = input match',
  '    case reference: String => Json.fromString(reference)',
  '    case _: bot.InputFile => Json.Null',
  ...inputs.flatMap(name => {
    const { variants, fields } = models.get(name)
    const head = ['', '  def ' + name + '(value: bot.' + name + '): Json =']
    if (variants) return [...head, '    value match', ...variants.map(v => {
      if (v === 'RichText.Plain') return '      case bot.RichText.Plain(text) => Json.fromString(text.value)'
      if (v === 'RichText.Sequence') return '      case bot.RichText.Sequence(items) => Json.fromValues(items.map(RichText))'
      return '      case item: bot.' + v + ' => Write.' + v + '(item)'
    })]
    if (!fields.length) return [...head, '    Json.obj()']
    return [...head, '    Json.obj(', '      ' + recordFields(fields, 'value').join(',\n      '), '    ).dropNullValues']
  })
])

function methodSource(name) {
  const { fields, result } = methods.get(name)
  const request = pascal(name) + 'Request'
  const response = pascal(name) + 'Response'
  const decl = [...fields].sort((a, b) => a.optional - b.optional).map(({ key, type, optional }) =>
    ident(key) + ': ' + (optional ? 'Option[' + scala(type) + '] = None' : scala(type)))
  const nested = reachable(fields.map(f => f.type)).some(n => fileModels.has(n))
  if (nested) decl.push('attachments: Map[String, bot.InputFile] = Map.empty')
  const files = fields.filter(f => f.type.startsWith('InputFile'))
  const params = fields.filter(f => f.type !== 'InputFile')
  const args = decl.length ? '(\n  ' + decl.join(',\n  ') + '\n)' : '()'
  const classes = [
    'final case class ' + request + args,
    'final case class ' + response + '(result: ' + scala(result) + ')' +
      (result === 'nt.Token' ? ':\n  override def toString: String = "' + response + '(<redacted>)"' : '')
  ]
  const signature = 'def ' + name + '(request: ' + request + '): F[' + response + ']'
  const impl = ['    ' + signature + ' =']
  if (files.length) {
    const pairs = files.map(f => q(f.key) + ' -> ' + (f.optional ? 'request.' + f.key : 'Some(request.' + f.key + ')'))
    impl.push('      val uploads = Vector(', '        ' + pairs.join(',\n        '),
      '      ).collect { case (key, Some(file: bot.InputFile)) => key -> file }.toMap')
  }
  if (params.length) impl.push('      val params = JsonObject(',
    '        ' + recordFields(params, 'request').join(',\n        '),
    '      ).filter { case (_, value) => !value.isNull }')
  const uploads = [files.length ? 'uploads' : '', nested ? 'request.attachments' : ''].filter(Boolean).join(' ++ ')
  const argsList = [q(name), params.length ? 'params' : 'JsonObject.empty', uploads].filter(Boolean).join(', ')
  impl.push('      api.call(' + argsList + ')(' + decoder(result) + '.map(' + response + '(_)))')
  return { classes, signature, impl }
}

for (const [group, list] of Object.entries(groups)) {
  const service = group + 'Service'
  const entries = list.split(' ').map(methodSource)
  const body = [
    ...entries.flatMap(m => [...m.classes, '']),
    'trait ' + service + '[F[_]]:',
    ...entries.map(m => '  ' + m.signature), '',
    'object ' + service + ':',
    '  def apply[F[_]](api: BotApi[F]): ' + service + '[F] = new ' + service + '[F]:',
    ...entries.flatMap((m, i) => i ? ['', ...m.impl] : m.impl)
  ]
  const code = body.join('\n')
  const circe = ['Decoder', 'Json', 'JsonObject'].filter(t => new RegExp('\\b' + t + '\\b').test(code))
  const imports = [code.includes('bot.') && 'bot', code.includes('nt.') && 'types as nt'].filter(Boolean)
  emit(service, ['import io.circe.{' + circe.join(', ') + '}',
    ...(imports.length ? ['import stelegram.{' + imports.join(', ') + '}'] : []), '', ...body])
}

if (!check) mkdirSync(output, { recursive: true })
for (const [path, content] of generated) {
  if (existsSync(path) && readFileSync(path, 'utf8').replaceAll('\r\n', '\n') === content) continue
  assert(!check, path + ' is stale')
  writeFileSync(path, content)
}
console.log(version, methods.size - 1, 'available methods + getUpdates,', Object.keys(groups).length,
  'services,', inputs.length, 'model encoders,', outputs.length, 'model decoders')
