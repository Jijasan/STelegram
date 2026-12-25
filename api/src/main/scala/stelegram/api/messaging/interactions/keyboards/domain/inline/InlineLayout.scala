package stelegram.api.messaging.interactions.keyboards.domain.inline

import cats.syntax.all.*
import stelegram.api.messaging.interactions.keyboards.domain.InlineKeyboardLayout
import stelegram.api.messaging.interactions.keyboards.domain.callback.CallbackCodec
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError
import stelegram.bot

final class InlineLayout[A] private[domain] (
  first: Row[A], rest: Vector[Row[A]], codec: CallbackCodec[A]
) extends InlineKeyboardLayout:
  def row(first: Key[A], rest: Key[A]*): InlineLayout[A] = append(Row.one(first).appendAll(rest))

  def append(line: Line[A]): InlineLayout[A] = new InlineLayout(first, rest :+ Row.normalize(line), codec)

  def append(section: Section[A]): InlineLayout[A] = new InlineLayout(first, rest ++ section.rows, codec)

  def prepend(section: Section[A]): InlineLayout[A] =
    section.rows.headOption match
      case Some(head) => new InlineLayout(head, section.rows.tail ++ toSection.rows, codec)
      case None => this

  def appendWhen(condition: Boolean)(line: => Line[A]): InlineLayout[A] =
    if condition then append(line) else this

  /** The receiving layout encodes both fragments with its own codec. */
  def ++(other: InlineLayout[A]): InlineLayout[A] = append(other.toSection)

  def toSection: Section[A] = new Section(first +: rest)

  def validate: Either[LayoutError, Markup] = InlineLayout.render(toSection.rows)(_.render(codec))

object InlineLayout:
  private[domain] def render[A](rows: Vector[Row[A]])(
    encode: Key[A] => Either[LayoutError, bot.InlineKeyboardButton]
  ): Either[LayoutError, bot.InlineKeyboardMarkup] =
    rows.zipWithIndex.traverse { (row, r) =>
      row.toVector.zipWithIndex.traverse { (key, c) =>
        encode(key).leftMap(LayoutError.AtButton(r, c, _))
      }
    }.map(buttons => bot.InlineKeyboardMarkup(buttons))

/** Compatibility builder. Each callback retains its individual codec. */
final class InlineRows private (rows: Vector[Row[Any]]) extends InlineKeyboardLayout:
  def row(first: InlineKey, rest: InlineKey*): InlineRows =
    new InlineRows(rows :+ Row.one[Any](first).appendAll(rest))

  def validate: Either[LayoutError, Markup] = InlineLayout.render(rows)(_.legacy)

object InlineRows:
  def apply(first: InlineKey, rest: InlineKey*): InlineRows =
    new InlineRows(Vector(Row.one[Any](first).appendAll(rest)))
