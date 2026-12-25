package stelegram.api.messaging.interactions.keyboards.domain.reply

import stelegram.api.messaging.interactions.keyboards.domain.ReplyKeyboardLayout
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError
import stelegram.types.InputFieldPlaceholder

final class ReplyRows private (
  first: ReplyRow, rest: Vector[ReplyRow], options: ReplyOptions
) extends ReplyKeyboardLayout:
  def row(first: ReplyElement, rest: ReplyElement*): ReplyRows = append(ReplyRow.one(first).appendAll(rest))

  def append(line: ReplyLine): ReplyRows = new ReplyRows(first, rest :+ ReplyRow.normalize(line), options)
  def append(section: ReplySection): ReplyRows = new ReplyRows(first, rest ++ section.rows, options)

  def prepend(section: ReplySection): ReplyRows =
    section.rows.headOption match
      case Some(head) => new ReplyRows(head, section.rows.tail ++ toSection.rows, options)
      case None => this

  def appendWhen(condition: Boolean)(line: => ReplyLine): ReplyRows =
    if condition then append(line) else this

  /** Append rows using the receiving keyboard's settings. */
  def ++(other: ReplyRows): ReplyRows = append(other.toSection)
  def toSection: ReplySection = new ReplySection(first +: rest)

  private def configure(next: ReplyOptions): ReplyRows = new ReplyRows(first, rest, next)

  def resized: ReplyRows = configure(options.copy(resized = true))
  def oneTime: ReplyRows = configure(options.copy(mode = DisplayMode.OneTime))
  def persistent: ReplyRows = configure(options.copy(mode = DisplayMode.Persistent))
  def selective: ReplyRows = configure(options.copy(selective = true))
  def placeholder(hint: InputFieldPlaceholder): ReplyRows = configure(options.copy(placeholder = Some(hint)))

  def validate: Either[LayoutError, Markup] = options.validate(first +: rest)

object ReplyRows:
  def apply(first: ReplyLine, rest: ReplyLine*): ReplyRows =
    new ReplyRows(ReplyRow.normalize(first), rest.iterator.map(ReplyRow.normalize).toVector, ReplyOptions())

  def from(section: ReplySection): Option[ReplyRows] =
    section.rows.headOption.map(first => new ReplyRows(first, section.rows.tail, ReplyOptions()))
