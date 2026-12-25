package stelegram.api.messaging.interactions.keyboards.domain.inline

type Line[+A] = Key[A] | Row[A]

/** A nonempty horizontal group. Widening is checked against the protocol at the menu boundary. */
final class Row[+A] private (val first: Key[A], val rest: Vector[Key[A]]):
  def size: Int = 1 + rest.size
  def toVector: Vector[Key[A]] = first +: rest

  def append[B >: A](key: Key[B]): Row[B] = new Row(first, rest :+ key)
  def appendAll[B >: A](keys: IterableOnce[Key[B]]): Row[B] = new Row(first, rest ++ keys)
  def ++[B >: A](other: Row[B]): Row[B] = appendAll(other.toVector)

  def addWhen[B >: A](condition: Boolean)(key: => Key[B]): Row[B] =
    if condition then append(key) else this

object Row:
  def one[A](key: Key[A]): Row[A] = new Row(key, Vector.empty)

  def from[A](keys: IterableOnce[Key[A]]): Option[Row[A]] =
    val it = keys.iterator
    it.nextOption().map(first => new Row(first, it.toVector))

  private[domain] def normalize[A](line: Line[A]): Row[A] = line match
    case key: Key[A] => one(key)
    case row: Row[A] => row
