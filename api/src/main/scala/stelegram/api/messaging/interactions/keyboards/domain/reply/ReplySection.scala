package stelegram.api.messaging.interactions.keyboards.domain.reply

import stelegram.api.messaging.interactions.keyboards.domain.Grid
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError

final class ReplySection private[domain] (val rows: Vector[ReplyRow]):
  def size: Int = rows.size
  def isEmpty: Boolean = rows.isEmpty
  def nonEmpty: Boolean = rows.nonEmpty
  def ++(other: ReplySection): ReplySection = new ReplySection(rows ++ other.rows)
  def append(line: ReplyLine): ReplySection = new ReplySection(rows :+ ReplyRow.normalize(line))
  def prepend(line: ReplyLine): ReplySection = new ReplySection(ReplyRow.normalize(line) +: rows)
  def when(condition: Boolean): ReplySection = if condition then this else ReplySection.empty

object ReplySection:
  val empty: ReplySection = new ReplySection(Vector.empty)
  def one(line: ReplyLine): ReplySection = new ReplySection(Vector(ReplyRow.normalize(line)))
  def from(lines: IterableOnce[ReplyLine]): ReplySection =
    new ReplySection(lines.iterator.map(ReplyRow.normalize).toVector)
  def when(condition: Boolean)(section: => ReplySection): ReplySection =
    if condition then section else empty

  def grid[T](items: IterableOnce[T], width: Int)(button: T => ReplyElement): Either[LayoutError, ReplySection] =
    Grid(items, width)(button)((first, rest) => ReplyRow.one(first).appendAll(rest))
      .map(rows => new ReplySection(rows))
