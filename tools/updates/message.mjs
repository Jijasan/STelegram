import assert from 'node:assert/strict'
import { botType, pascal } from '../method-schema.mjs'

// Telegram's JsonMessage serializes one content branch plus independent metadata.
// https://github.com/tdlib/telegram-bot-api/blob/master/telegram-bot-api/Client.cpp
const paired = { animation: 'document', live_photo: 'photo', venue: 'location' }
const above = ['animation', 'live_photo', 'paid_media', 'photo', 'video', 'widget']
const captioned = [...above, 'audio', 'document', 'voice']
const spoilers = ['animation', 'live_photo', 'photo', 'video']
const album = ['audio', 'document', 'live_photo', 'photo', 'video']
const modifiers = ['entities', 'link_preview_options', 'caption', 'caption_entities',
  'show_caption_above_media', 'has_media_spoiler', 'media_group_id']
const quote = s => JSON.stringify(s)
const strings = keys => keys.map(quote).join(', ')
const qualify = value => botType(value).replace(/(?<![.\w])([A-Z]\w*)/g,
  name => ['None', 'Option', 'Vector'].includes(name) ? name : 'bot.' + name)
const payload = f => qualify(f.type.replace(/^Option\[(.+)\]$/, '$1'))

export function messages(fields, declarations, params) {
  const byKey = new Map(fields.map(f => [f.key, f]))
  const first = fields.findIndex(f => f.key === 'text')
  assert(first > 0)
  const metadata = fields.filter((f, i) => !modifiers.includes(f.key) && (i < first ||
    ['suggested_post_info', 'effect_id', 'reply_markup'].includes(f.key)))
  const kinds = fields.filter(f => !metadata.includes(f) && !modifiers.includes(f.key))
  for (const key of [...modifiers, ...captioned, ...spoilers, ...album, ...Object.keys(paired), ...Object.values(paired)])
    assert(byKey.has(key), 'Missing Message field ' + key)
  const grouped = [
    'message_id', 'ephemeral_message_id', 'receiver_user', 'guest_query_id', 'guest_bot_caller_user', 'guest_bot_caller_chat',
    'chat', 'from', 'sender_chat', 'sender_tag', 'sender_boost_count', 'author_signature', 'suggested_post_info', 'effect_id',
    'business_connection_id', 'sender_business_bot', 'forward_origin', 'is_automatic_forward',
    'message_thread_id', 'is_topic_message', 'direct_messages_topic', 'reply_to_message', 'external_reply',
    'reply_to_story', 'quote', 'reply_to_checklist_task_id', 'reply_to_poll_option_id',
    'has_protected_content', 'is_from_offline', 'is_paid_post'
  ]
  for (const key of grouped) assert(metadata.includes(byKey.get(key)), 'Missing metadata field ' + key)
  const independent = metadata.filter(f => !grouped.includes(f.key))
  assert.deepEqual(independent.map(f => f.key), ['date', 'via_bot', 'edit_date', 'paid_star_count', 'reply_markup'],
    'Review new Message metadata before exposing it as an independent field')
  const args = params([
    'identity: MessageContext.Identity',
    'source: MessageContext.Source',
    ...independent.map(f => qualify(declarations[fields.indexOf(f)])),
    'guest: MessageContext.Guest = MessageContext.Guest.Absent',
    'business: MessageContext.Business = MessageContext.Business.Personal',
    'forward: MessageContext.Forward = MessageContext.Forward.Original',
    'conversation: MessageContext.Conversation = MessageContext.Conversation.InChat()',
    'flags: Set[MessageContext.Flag] = Set.empty',
    'content: MessageContent.Data = MessageContent.Empty'])
  const source = [
    'final case class MessageContent' + args + ':',
    '  export source.{chat, sender, senderTag, senderBoostCount, authorSignature, suggestedPostInfo, effectId}',
    '  export source.sender.{from, senderChat}',
    '  export guest.{guestCaller, guestQueryId}', '',
    '  def messageId: nt.MessageId = identity.messageId',
    '  def mediaGroupId: Option[nt.MediaGroupId] = content.mediaGroupId',
    '  def businessConnectionId: Option[nt.BusinessConnectionId] = business.connectionId',
    '  def topic: MessageContext.Topic = conversation.topic',
    '  def replyTarget: MessageContext.ReplyTarget = conversation.target',
    '  def replyToMessage: Option[bot.MessageContent] = conversation.replyToMessage',
    '  def text: Option[nt.Text] = content.text',
    '  def entities: Vector[bot.messaging.messages.entities.MessageEntity] = content.entities',
    '  def caption: Option[nt.Caption] = content.caption',
    '  def captionEntities: Vector[bot.messaging.messages.entities.MessageEntity] = content.captionEntities'
  ]
  const decoder = ['  given decoder: Decoder[MessageContent] = TelegramMessage.decoder']
  const cases = []
  const readers = []
  for (const f of kinds) {
    const key = f.key
    const name = pascal(key)
    const type = payload(f)
    const inputs = ['value: ' + type]
    const reads = ['c.get[' + type + '](' + quote(key) + ')']
    if (paired[key]) {
      const field = paired[key]
      const other = payload(byKey.get(field))
      inputs.push(field + ': ' + other)
      reads.push('c.get[' + other + '](' + quote(field) + ')')
    }
    if (key === 'text') {
      inputs.push('entities: Vector[bot.messaging.messages.entities.MessageEntity] = Vector.empty',
        'linkPreviewOptions: Option[bot.LinkPreviewOptions] = None')
      reads.push('readEntities(c, "entities")', 'c.get[Option[bot.LinkPreviewOptions]]("link_preview_options")')
    }
    if (captioned.includes(key)) {
      inputs.push('caption: Option[MessageContent.Caption' + (above.includes(key) ? '' : '.Below') + '] = None')
      reads.push(above.includes(key) ? 'mediaCaption(c)' : 'below(c)')
    }
    if (spoilers.includes(key)) {
      inputs.push('spoiler: Spoiler = Spoiler.Visible')
      reads.push('c.get[Option[true]]("has_media_spoiler").map(_.fold(Spoiler.Visible)(_ => Spoiler.Hidden))')
    }
    if (album.includes(key)) {
      inputs.push('album: Album = Album.Single')
      reads.push('readAlbum(c)')
    }
    const decl = type === 'true' ? '' : inputs.length === 1 ? '(' + inputs[0] + ')' : params(inputs, '  ')
    cases.push('  case ' + name + decl + (captioned.includes(key)
      ? ' extends Data with MessageContent.' + (album.includes(key) ? 'AlbumMedia' : 'Captioned') : ''))
    const read = type === 'true' ? reads[0] + '.map(_ => ' + name + ')'
      : reads.length === 1 ? reads[0] + '.map(' + name + '.apply)'
      : '(\n      ' + reads.join(',\n      ') + '\n    ).mapN(' + name + '.apply)'
    readers.push('    ' + quote(key) + ' -> (c => ' + read + ')')
  }
  const content = [
    ...source, '',
    'object MessageContent:',
    '  export MessageContext.*', '',
    '  def apply(identity: Identity, date: nt.Date, chat: bot.Chat, content: Data): MessageContent =',
    '    MessageContent(identity, Source.Ordinary(chat), date, content = content)', '',
    '  def apply(identity: Identity, date: nt.Date, chat: bot.Chat): MessageContent =',
    '    MessageContent(identity, date, chat, Empty)', '',
    '  /** Standalone data without a source identity or Telegram operations. */',
    '  enum Data:',
    '    case Empty',
    ...cases.map(line => '  ' + line.replaceAll('\n', '\n  ')), '',
    '  object Data:',
    '    given dataDecoder: Decoder[Data] = TelegramMessage.dataDecoder', '',
    '    extension (content: Data)',
    '      def mediaGroupId: Option[nt.MediaGroupId] = content match',
    '        case media: AlbumMedia => media.album match',
    '          case Album.Grouped(id) => Some(id)',
    '          case Album.Single => None',
    '        case _ => None', '',
    '      def text: Option[nt.Text] = content match',
    '        case Text(value, _, _) => Some(value)',
    '        case _ => None', '',
    '      def entities: Vector[bot.messaging.messages.entities.MessageEntity] = content match',
    '        case Text(_, spans, _) => spans',
    '        case _ => Vector.empty', '',
    '      private def formattedCaption: Option[Caption] = content match',
    '        case media: Captioned => media.caption',
    '        case _ => None', '',
    '      def caption: Option[nt.Caption] = formattedCaption.map(_.text)',
    '      def captionEntities: Vector[bot.messaging.messages.entities.MessageEntity] = formattedCaption.fold(Vector.empty[bot.messaging.messages.entities.MessageEntity])(_.entities)', '',
    '  export Data.{text as _, entities as _, caption as _, captionEntities as _, mediaGroupId as _, *}', '',
    '  /** Only supported media can place their caption above the attachment. */',
    '  enum Caption:',
    '    def text: nt.Caption',
    '    def entities: Vector[bot.messaging.messages.entities.MessageEntity]',
    '    case Below(text: nt.Caption, entities: Vector[bot.messaging.messages.entities.MessageEntity] = Vector.empty)',
    '    case Above(text: nt.Caption, entities: Vector[bot.messaging.messages.entities.MessageEntity] = Vector.empty)', '',
    '  sealed trait AlbumMedia extends Captioned:',
    '    def album: Album', '',
    '  sealed trait Captioned:',
    '    def caption: Option[Caption]', '',
    '    /** Replace or remove the caption without changing the attachment or its presentation. */',
    '    final def withCaption(text: Option[nt.Caption], entities: Vector[bot.messaging.messages.entities.MessageEntity]): Data =',
    '      val below: Option[Caption.Below] = text.map(Caption.Below(_, entities))',
    '      val positioned = caption match',
    '        case Some(_: Caption.Above) => text.map(Caption.Above(_, entities))',
    '        case _ => below',
    '      this match',
    ...captioned.map(k => '        case m: ' + pascal(k) + ' => m.copy(caption = ' +
      (above.includes(k) ? 'positioned' : 'below') + ')')
  ]
  const telegram = [
    '/** Wire fields decoded alongside the single content branch of the same JSON object. */',
    'private[messages] final case class TelegramMessage' +
      params(metadata.map(f => f.id + ': ' + qualify(f.type))), '',
    'private[messages] object TelegramMessage:',
    '  import MessageContent.*', '',
    '  private def readAlbum(c: HCursor): Decoder.Result[Album] =',
    '    c.get[Option[nt.MediaGroupId]]("media_group_id").map(_.fold[Album](Album.Single)(Album.Grouped(_)))', '',
    '  private def readEntities(c: HCursor, key: String): Decoder.Result[Vector[bot.messaging.messages.entities.MessageEntity]] =',
    '    c.get[Vector[bot.messaging.messages.entities.MessageEntity]](key)(using stelegram.OptionalVector.decoder)', '',
    '  private def below(c: HCursor): Decoder.Result[Option[Caption.Below]] =',
    '    (c.get[Option[nt.Caption]]("caption"), readEntities(c, "caption_entities")).mapN { (text, spans) =>',
    '      text.map(Caption.Below(_, spans))',
    '    }', '',
    '  private def mediaCaption(c: HCursor): Decoder.Result[Option[Caption]] =',
    '    (below(c), c.get[Option[true]]("show_caption_above_media")).mapN { (caption, above) =>',
    '      if above.isDefined then caption.map(v => Caption.Above(v.text, v.entities)) else caption',
    '    }', '',
    '  private val readers: Map[String, HCursor => Decoder.Result[Data]] = Map(',
    readers.join(',\n'),
    '  )', '',
    '  // Compatibility fields belong to the same payload as their primary field.',
    '  private val paired = Map(' + Object.entries(paired).map(([k,v]) => quote(k) + ' -> ' + quote(v)).join(', ') + ')',
    '  private val captioned = Set(' + strings(captioned) + ')',
    '  private val above = Set(' + strings(above) + ')',
    '  private val spoilers = Set(' + strings(spoilers) + ')', '',
    '  private val album = Set(' + strings(album) + ')', '',
    '  val dataDecoder: Decoder[Data] = Decoder.instance { c =>',
    '    val present = c.keys.iterator.flatten.filter { key =>',
    '      c.downField(key).focus.exists { value =>',
    '        !value.isNull && !((key == "entities" || key == "caption_entities") && value.asArray.exists(_.isEmpty))',
    '      }',
    '    }.toSet',
    '    val primary = present.intersect(readers.keySet) -- present.flatMap(paired.get)',
    '    def invalid(reason: String) = Left(DecodingFailure(reason, c.history))',
    '    if primary.size > 1 then invalid("Conflicting message content: " + primary.toList.sorted.mkString(", "))',
    '    else if present("media_group_id") && !primary.exists(album) then invalid("Unsupported album content")',
    '    else if (present("entities") || present("link_preview_options")) && !primary("text") then',
    '      invalid("Text formatting requires a text message")',
    '    else if present("caption") && !primary.exists(captioned) then invalid("Unsupported message caption")',
    '    else if present("caption_entities") && !present("caption") then invalid("Missing caption for entities")',
    '    else if present("show_caption_above_media") && !(present("caption") && primary.exists(above)) then',
    '      invalid("Unsupported caption position")',
    '    else if present("has_media_spoiler") && !primary.exists(spoilers) then invalid("Unsupported media spoiler")',
    '    else primary.headOption.fold[Decoder.Result[Data]](Right(Empty))(key => readers(key)(c))',
    '  }', '',
    '  val decoder: Decoder[MessageContent] =',
    '    (ConfiguredDecoder.derived[TelegramMessage], dataDecoder).tupled.emap(context.MessageDecoder.decode)'
  ]
  return { telegram, content, decoder }
}
