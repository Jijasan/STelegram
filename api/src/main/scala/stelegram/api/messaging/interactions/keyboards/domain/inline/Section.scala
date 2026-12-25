package stelegram.api.messaging.interactions.keyboards.domain.inline

/** A vertical fragment. Empty sections are valid but cannot be sent alone. */
final class Section[+A] private[domain] (val rows: Vector[Row[A]]):
  def size: Int = rows.size
  def isEmpty: Boolean = rows.isEmpty
  def nonEmpty: Boolean = rows.nonEmpty
  def ++[B >: A](other: Section[B]): Section[B] = new Section(rows ++ other.rows)
  def append[B >: A](line: Line[B]): Section[B] = new Section(rows :+ Row.normalize(line))
  def prepend[B >: A](line: Line[B]): Section[B] = new Section(Row.normalize(line) +: rows)
  def when(condition: Boolean): Section[A] = if condition then this else Section.empty

object Section:
  def empty[A]: Section[A] = new Section(Vector.empty)
  def one[A](line: Line[A]): Section[A] = new Section(Vector(Row.normalize(line)))
  def from[A](lines: IterableOnce[Line[A]]): Section[A] = new Section(lines.iterator.map(Row.normalize).toVector)
  def when[A](condition: Boolean)(section: => Section[A]): Section[A] =
    if condition then section else empty
