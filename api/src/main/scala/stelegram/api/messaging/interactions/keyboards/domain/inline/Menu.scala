package stelegram.api.messaging.interactions.keyboards.domain.inline

import stelegram.api.messaging.interactions.keyboards.domain.callback.CallbackCodec
import stelegram.api.messaging.interactions.keyboards.domain.Grid
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError

/** Fixes the protocol and the codec for every callback in the resulting layout. */
final class Menu[A](using codec: CallbackCodec[A]):
  def apply(first: Line[A], rest: Line[A]*): InlineLayout[A] =
    new InlineLayout(Row.normalize(first), rest.iterator.map(Row.normalize).toVector, codec)

  def apply(prefix: Section[A], first: Line[A], rest: Line[A]*): InlineLayout[A] =
    apply(first, rest*).prepend(prefix)

  def row(first: Key[A], rest: Key[A]*): Row[A] = Row.one(first).appendAll(rest)

  def section(rows: IterableOnce[Line[A]]): Section[A] = Section.from(rows)

  def from(section: Section[A]): Option[InlineLayout[A]] =
    section.rows.headOption.map(first => new InlineLayout(first, section.rows.tail, codec))

  def grid[T](items: IterableOnce[T], width: Int)(button: T => Key[A]): Either[LayoutError, Section[A]] =
    Grid(items, width)(button)((first, rest) => Row.one(first).appendAll(rest))
      .map(rows => new Section(rows))
