import assert from 'node:assert/strict'
import { botType, pascal } from '../method-schema.mjs'

// Telegram's JsonMessage serializes one content branch plus independent metadata.
// https://github.com/tdlib/telegram-bot-api/blob/master/telegram-bot-api/Client.cpp
const paired = { animation: 'document', live_photo: 'photo', venue: 'location' }
const above = ['animation', 'live_photo', 'paid_media', 'photo', 'video', 'widget']
const captioned = [...above, 'audio', 'document', 'voice']
const spoilers = ['animation', 'live_photo', 'photo', 'video']
const modifiers = ['entities', 'link_preview_options', 'caption', 'caption_entities',
  'show_caption_above_media', 'has_media_spoiler']
const quote = s => JSON.stringify(s)
const strings = keys => keys.map(quote).join(', ')
const payload = f => f.type.replace(/^Option\[(.+)\]$/, '$1')
  .replace(/(?<![.\w])([A-Z]\w*)/g, n => n === 'Vector' ? n : 'bot.' + n)

export function messages(fields, declarations, params) {
  const byKey = new Map(fields.map(f => [f.key, f]))
  const first = fields.findIndex(f => f.key === 'text')
  assert(first > 0)
  const metadata = fields.filter((f, i) => i < first ||
    ['suggested_post_info', 'effect_id', 'reply_markup'].includes(f.key))
  const kinds = fields.filter(f => !metadata.includes(f) && !modifiers.includes(f.key))
  for (const key of [...modifiers, ...captioned, ...spoilers, ...Object.keys(paired), ...Object.values(paired)])
    assert(byKey.has(key), 'Missing Message field ' + key)
  const args = params([...metadata.map(f => declarations[fields.indexOf(f)]),
    'content: MessageContent.Data = MessageContent.Empty'])
  const source = [
    'final case class MessageContent' + args + ':',
    '  def text: Option[nt.Text] = content.text',
    '  def entities: Vector[MessageEntity] = content.entities',
    '  def caption: Option[nt.Caption] = content.caption',
    '  def caption_entities: Vector[MessageEntity] = content.caption_entities'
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
      inputs.push('entities: Vector[bot.MessageEntity] = Vector.empty',
        'link_preview_options: Option[bot.LinkPreviewOptions] = None')
      reads.push('readEntities(c, "entities")', 'c.get[Option[bot.LinkPreviewOptions]]("link_preview_options")')
    }
    if (captioned.includes(key)) {
      inputs.push('caption: Option[MessageContent.Caption' + (above.includes(key) ? '' : '.Below') + '] = None')
      reads.push(above.includes(key) ? 'mediaCaption(c)' : 'below(c)')
    }
    if (spoilers.includes(key)) {
      inputs.push('has_media_spoiler: Option[true] = None')
      reads.push('c.get[Option[true]]("has_media_spoiler")')
    }
    const decl = type === 'true' ? '' : inputs.length === 1 ? '(' + inputs[0] + ')' : params(inputs, '  ')
    cases.push('  case ' + name + decl + (captioned.includes(key)
      ? ' extends Data with MessageContent.Captioned' : ''))
    const read = type === 'true' ? reads[0] + '.map(_ => ' + name + ')'
      : reads.length === 1 ? reads[0] + '.map(' + name + '.apply)'
      : '(\n      ' + reads.join(',\n      ') + '\n    ).mapN(' + name + '.apply)'
    readers.push('    ' + quote(key) + ' -> (c => ' + read + ')')
  }
  const content = [
    ...source, '',
    'object MessageContent:',
    '  /** Standalone data without a source identity or Telegram operations. */',
    '  enum Data:',
    '    case Empty',
    ...cases.map(line => '  ' + line.replaceAll('\n', '\n  ')), '',
    '  object Data:',
    '    given dataDecoder: Decoder[Data] = TelegramMessage.dataDecoder', '',
    '    extension (content: Data)',
    '      def text: Option[nt.Text] = content match',
    '        case Text(value, _, _) => Some(value)',
    '        case _ => None', '',
    '      def entities: Vector[bot.MessageEntity] = content match',
    '        case Text(_, spans, _) => spans',
    '        case _ => Vector.empty', '',
    '      private def formattedCaption: Option[Caption] = content match',
    '        case media: Captioned => media.caption',
    '        case _ => None', '',
    '      def caption: Option[nt.Caption] = formattedCaption.map(_.text)',
    '      def caption_entities: Vector[bot.MessageEntity] = formattedCaption.fold(Vector.empty[bot.MessageEntity])(_.entities)', '',
    '  export Data.{text as _, entities as _, caption as _, caption_entities as _, *}', '',
    '  /** Only supported media can place their caption above the attachment. */',
    '  enum Caption:',
    '    def text: nt.Caption',
    '    def entities: Vector[bot.MessageEntity]',
    '    case Below(text: nt.Caption, entities: Vector[bot.MessageEntity] = Vector.empty)',
    '    case Above(text: nt.Caption, entities: Vector[bot.MessageEntity] = Vector.empty)', '',
    '  sealed trait Captioned:',
    '    def caption: Option[Caption]', '',
    '    /** Replace or remove the caption without changing the attachment or its presentation. */',
    '    final def withCaption(text: Option[nt.Caption], entities: Vector[bot.MessageEntity]): Data =',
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
      params(metadata.map(f => f.id + ': ' + botType(f.type))), '',
    'private[messages] object TelegramMessage:',
    '  import MessageContent.*', '',
    '  private def readEntities(c: HCursor, key: String): Decoder.Result[Vector[bot.MessageEntity]] =',
    '    c.get[Vector[bot.MessageEntity]](key)(using stelegram.OptionalVector.decoder)', '',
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
    '  val dataDecoder: Decoder[Data] = Decoder.instance { c =>',
    '    val present = c.keys.iterator.flatten.filter { key =>',
    '      c.downField(key).focus.exists { value =>',
    '        !value.isNull && !((key == "entities" || key == "caption_entities") && value.asArray.exists(_.isEmpty))',
    '      }',
    '    }.toSet',
    '    val primary = present.intersect(readers.keySet) -- present.flatMap(paired.get)',
    '    def invalid(reason: String) = Left(DecodingFailure(reason, c.history))',
    '    if primary.size > 1 then invalid("Conflicting message content: " + primary.toList.sorted.mkString(", "))',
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
    '    (Decoder.derived[TelegramMessage], dataDecoder).mapN { (header, content) =>',
    '      header.into[MessageContent].withFieldConst(_.content, content).transform',
    '    }'
  ]
  return { telegram, content, decoder }
}
