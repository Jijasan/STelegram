package stelegram.api.syntax

import cats.Monoid
import cats.syntax.all.*
import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.bot.{MessageEntity, TextFormat, User}
import stelegram.bot.MessageEntity.Kind
import stelegram.types.{Option as _, Seq as _, *}

/** Literal Telegram text with UTF-16 entity ranges. No markup parsing or escaping required. */
final case class FormattedText(text: Text, entities: Vector[MessageEntity] = Vector.empty):
  def +(other: FormattedText): FormattedText = this |+| other

  def toRequest: SendMessageRequest =
    SendMessageRequest(text, format = if entities.isEmpty then TextFormat.Plain else TextFormat.Entities(entities))

object FormattedText:
  given Monoid[FormattedText] with
    def empty: FormattedText = FormattedText(Text(""))
    def combine(left: FormattedText, right: FormattedText): FormattedText =
      val shift = left.text.value.length
      val shifted = right.entities.map(e => e.copy(offset = Offset(shift + e.offset.value)))
      FormattedText(Text(left.text.value + right.text.value), left.entities ++ shifted)

extension (text: Text)
  private def entity(kind: Kind): FormattedText =
    val length = text.value.lastIndexWhere(c => !c.isWhitespace) + 1
    val span = MessageEntity(Offset(0), Length(length), kind)
    FormattedText(text, Option.when(length > 0)(span).toVector)

  def bold: FormattedText = text.entity(Kind.Bold)
  def italic: FormattedText = text.entity(Kind.Italic)
  def underline: FormattedText = text.entity(Kind.Underline)
  def strikethrough: FormattedText = text.entity(Kind.Strikethrough)
  def spoiler: FormattedText = text.entity(Kind.Spoiler)
  def blockquote: FormattedText = text.entity(Kind.Blockquote)
  def expandableBlockquote: FormattedText = text.entity(Kind.ExpandableBlockquote)
  def code: FormattedText = text.entity(Kind.Code)
  def pre: FormattedText = text.entity(Kind.Pre())
  def pre(language: Language): FormattedText = text.entity(Kind.Pre(Some(language)))
  def link(url: Url): FormattedText = text.entity(Kind.TextLink(url))
  def mention(user: User): FormattedText = text.entity(Kind.TextMention(user))
  def customEmoji(id: CustomEmojiId): FormattedText =
    text.entity(Kind.CustomEmoji(id))
  def dateTime(time: UnixTime, format: Option[DateTimeFormat] = None): FormattedText =
    text.entity(Kind.DateTime(time, format))

extension (context: StringContext)
  private def literal(args: Seq[Text]): Text = Text(context.s(args.map(_.value)*))

  def bold(args: Text*): FormattedText = context.literal(args).bold
  def italic(args: Text*): FormattedText = context.literal(args).italic
  def underline(args: Text*): FormattedText = context.literal(args).underline
  def strikethrough(args: Text*): FormattedText = context.literal(args).strikethrough
  def spoiler(args: Text*): FormattedText = context.literal(args).spoiler
  def blockquote(args: Text*): FormattedText = context.literal(args).blockquote
  def expandableBlockquote(args: Text*): FormattedText = context.literal(args).expandableBlockquote
  def code(args: Text*): FormattedText = context.literal(args).code
  def pre(args: Text*): FormattedText = context.literal(args).pre

  /** Interpolate typed text and formatted fragments, preserving each fragment's entities. */
  def tg(args: (Text | FormattedText)*): FormattedText =
    val literals = context.parts.toVector.map(part => FormattedText(Text(StringContext.processEscapes(part))))
    val values = args.map {
      case formatted: FormattedText => formatted

      // The only remaining member of the union is the opaque Text type.
      case plain: Text @unchecked => FormattedText(plain)
    }
    literals.zip(values).foldMap((literal, value) => literal |+| value) |+| literals.last
