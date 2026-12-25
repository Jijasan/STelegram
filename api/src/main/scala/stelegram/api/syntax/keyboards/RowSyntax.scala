package stelegram.api.syntax.keyboards

object RowSyntax:
  def row[A](first: Key[A], rest: Key[A]*): Row[A] = Row.one(first).appendAll(rest)
  def row(first: ReplyElement, rest: ReplyElement*): ReplyRow = ReplyRow.one(first).appendAll(rest)

  extension [A](first: Key[A])
    def |[B >: A](other: Key[B]): Row[B] = Row.one[B](first).append(other)

  extension [A](first: Row[A])
    def |[B >: A](other: Key[B]): Row[B] = first.append(other)

  extension (first: ReplyElement)
    def |(other: ReplyElement): ReplyRow = ReplyRow.one(first).append(other)

  extension (first: ReplyRow)
    def |(other: ReplyElement): ReplyRow = first.append(other)
