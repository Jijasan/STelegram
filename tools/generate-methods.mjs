// Generate the Available methods section plus the polling endpoint.
// Read the checked-in Scala ADTs to keep the generated wire codecs in sync.
import assert from 'node:assert/strict'
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { posix } from 'node:path'
import { botType, pascal, reachable, readMethods, vectorCodecs } from './method-schema.mjs'
import { serviceArea, folderFor } from './layout.mjs'

const html = readFileSync('target/api.html', 'utf8')
const version = html.match(/Bot API \d+\.\d+/)[0]
const root = 'bot/src/main/scala/stelegram'
const output = 'api/src/main/scala/stelegram/api'
const check = process.argv.includes('--check')
const generated = new Map()
const ident = key => ['type', 'inline', 'match', 'export', 'given'].includes(key) ? '\x60' + key + '\x60' : key
const q = JSON.stringify

function scalaSources(pkg, parse) {
  return readdirSync(root + '/' + pkg, { recursive: true }).filter(f => f.endsWith('.scala') && !f.endsWith('Exports.scala')).flatMap(f => {
    const source = readFileSync(root + '/' + pkg + '/' + f, 'utf8').replaceAll('\r', '')
    return parse(source, posix.basename(f.replaceAll('\\', '/'), '.scala'))
  })
}

const scalars = new Map(scalaSources('types', s =>
  [...s.matchAll(/opaque type (\w+) = ([^\n]+)/g)].map(([, name, base]) => [name, base])))
const models = new Map(scalaSources('bot', (s, name) => {
  assert(s.includes(version), 'Regenerate Bot API models first')
  const definition = s.split('\nobject ')[0]
  const alias = definition.match(/^type \w+ = (\w+)$/m)
  if (alias) return [[name, { variants: [alias[1]] }]]
  if (definition.includes('enum ' + name + ':')) {
    const variants = [...new Set([...definition.matchAll(/\bbot\.(\w+)/g)].map(m => m[1]))]
    assert(variants.length, 'Missing payloads for ' + name)
    return [[name, { variants }]]
  }
  const union = definition.match(/type \w+ =\n  ([^]*?)(?=\n\n|\n$)/)
  if (union) return [[name, { variants: union[1].replaceAll(/stelegram\.bot\.(?:\w+\.)+/g, '').split(' |\n  ') }]]
  const fields = [...definition.matchAll(/^  \x60?(\w+)\x60?: ([^,\n]+?)(?: = .*?)?,?$/gm)]
    .map(([, key, type]) => ({ key, type }))
  assert(fields.length || s.includes('()') || s.includes('class InputFile('), s)
  return [[name, { fields }]]
}))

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

const methods = readMethods(html, models, scalars)
assert.deepEqual([...methods.keys()].sort(), Object.values(groups).flatMap(s => s.split(' ')).sort())

const scala = t => t.replace(/(?<![.\w])\w+/g, n => models.has(n) ? 'bot.' + botType(n) : n)
const fileModels = new Set([...html.matchAll(/<h4>.*?<\/a>([A-Z]\w*)<\/h4>([\s\S]*?)(?=<h[34]>)/g)]
  .filter(([, , body]) => body.includes('attach://')).map(([, name]) => name))

const header = '// Generated by tools/generate-methods.mjs. Do not edit.'
function emit(file, lines, pkg = '', folder = '') {
  const namespace = pkg ? 'stelegram.api.' + pkg : 'stelegram.api'
  const path = posix.join(output, pkg.replaceAll('.', '/'), folder, file + '.scala')
  assert(!generated.has(path), path)
  const source = [header,
    '// https://core.telegram.org/bots/api#available-methods — ' + version,
    'package ' + namespace, '', ...lines, ''].join('\n')
  generated.set(path, source)
}

function methodSource(pkg, name, folder) {
  const { fields, result } = methods.get(name)
  const request = pascal(name) + 'Request'
  const response = pascal(name) + 'Response'
  const decl = [...fields].sort((a, b) => a.optional - b.optional).map(({ key, type, optional, fixed, emptyVector }) => {
    const field = emptyVector ? scala(type) + ' = Vector.empty' : optional ? 'Option[' + scala(type) + '] = None' : scala(type)
    return ident(key) + ': ' + field + (fixed ? ' = ' + type : '')
  })
  const nested = [...reachable(models, fields.map(f => f.type))].some(n => fileModels.has(n))
  if (nested) decl.push('attachments: Map[nt.AttachmentName, bot.InputFile] = Map.empty')
  const files = fields.filter(f => f.type.startsWith('InputFile'))
  const args = decl.length ? '(\n  ' + decl.join(',\n  ') + '\n)' : '()'
  const fileArgs = files.map(f => 'nt.AttachmentName(' + q(f.key) + ') -> ' +
    (f.optional ? 'r.' + f.key : 'Some(r.' + f.key + ')'))
  const getFiles = [
    files.length ? 'BotMethod.uploads(\n      ' + fileArgs.join(',\n      ') + '\n    )' : '',
    nested ? 'r.attachments' : ''
  ].filter(Boolean).join(' ++ ')
  const requestClass = 'final case class ' + request + args
  const methodLink = '[' + name + '](https://core.telegram.org/bots/api#' + name.toLowerCase() + ')'
  emit(request, [
    'import io.circe.Encoder',
    'import stelegram.api.BotMethod',
    'import stelegram.api.' + pkg + '.domain.responses.' + response,
    ...(requestClass.includes('bot.') ? ['import stelegram.bot'] : []),
    'import stelegram.types as nt', '',
    '/** Parameters for ' + methodLink + '. */', requestClass, '',
    'object ' + request + ':',
    ...vectorCodecs(fields, 'Encoder', scala),
    '  given encoder: Encoder.AsObject[' + request + '] = ' + (nested
      ? 'Encoder.AsObject.derived[' + request + '].mapJsonObject(_.remove("attachments"))'
      : 'Encoder.AsObject.derived'),
    '  given method: BotMethod[' + request + ', ' + response + '] =',
    '    BotMethod(nt.BotMethodName(' + q(name) + ')' + (getFiles ? ', r => ' + getFiles : '') + ')'
  ], pkg + '.domain.requests', folder)

  const resultType = result === 'true' ? 'true = true' : scala(result)
  emit(response, [
    'import io.circe.Decoder',
    ...(resultType.includes('bot.') ? ['import stelegram.bot'] : []),
    ...(resultType.includes('nt.') ? ['import stelegram.types as nt'] : []), '',
    '/** Result of ' + methodLink + '. */',
    'final case class ' + response + '(result: ' + resultType + ')' +
      (result === 'nt.Token' ? ':\n  override def toString: String = "' + response + '(<redacted>)"' : ''), '',
    'object ' + response + ':',
    '  given decoder: Decoder[' + response + '] = Decoder.derived'
  ], pkg + '.domain.responses', folder)
  return 'def ' + name + '(request: ' + request + '): F[' + response + ']'
}

for (const [group, list] of Object.entries(groups)) {
  const service = group + 'Service'
  const short = group.toLowerCase()
  const pkg = serviceArea(group) + '.' + short
  const names = list.split(' ')
  const signatures = names.map(name => methodSource(pkg, name, folderFor(group, name)))
  const imports = ['requests', 'responses'].map(kind => 'import stelegram.api.' + pkg + '.domain.' + kind + '.*')
  emit(service, [
    'import stelegram.api.BotApi', ...imports, '',
    'trait ' + service + '[F[_]]:',
    ...signatures.flatMap((signature, i) => [
      '  /** [Telegram Bot API · ' + names[i] + '](https://core.telegram.org/bots/api#' + names[i].toLowerCase() + ') */',
      '  ' + signature
    ]), '',
    'object ' + service + ':',
    '  def apply[F[_]: ' + service + ' as service]: ' + service + '[F] = service',
    '  def apply[F[_]](api: BotApi[F]): ' + service + '[F] = Live(api)',
    '  given [F[_]: BotApi as api]: ' + service + '[F] = Live(api)', '',
    '  private final class Live[F[_]](api: BotApi[F]) extends ' + service + '[F]:',
    ...signatures.map(signature => '    ' + signature + ' = api.call(request)')
  ], pkg)
  const legacy = 'stelegram.api.' + short
  const current = 'stelegram.api.' + pkg
  generated.set(posix.join(output, pkg.replaceAll('.', '/'), 'Exports.scala'), [
    header, 'package ' + legacy, '',
    'export ' + current + '.' + service,
    ...['Request', 'Response'].map(suffix => {
      const domain = 'domain.' + suffix.toLowerCase() + 's'
      return 'package ' + domain + ' {\n  export ' + current + '.' + domain + '.{' +
        names.map(name => pascal(name) + suffix).join(', ') + '}\n}'
    }), ''
  ].join('\n'))
}

for (const [path, content] of generated) {
  if (existsSync(path) && readFileSync(path, 'utf8').replaceAll('\r\n', '\n') === content) continue
  assert(!check, path + ' is stale')
  mkdirSync(posix.dirname(path), { recursive: true })
  writeFileSync(path, content)
}
// Moving a method between services must not leave a second copy of its models.
if (check) {
  for (const file of readdirSync(output, { recursive: true })) {
    const path = posix.join(output, file.replaceAll('\\', '/'))
    if (!file.endsWith('.scala') || generated.has(path)) continue
    assert(!readFileSync(path, 'utf8').startsWith(header), path + ' is obsolete')
  }
}
console.log(version, methods.size - 1, 'available methods + getUpdates,', Object.keys(groups).length,
  'services')
