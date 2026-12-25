package stelegram.api.syntax.keyboards

object keyboard:
  def of[A](using CallbackCodec[A]): Menu[A] = new Menu[A]

  def row(first: InlineKey, rest: InlineKey*): InlineRows = InlineRows(first, rest*)

object replyKeyboard:
  val remove: KeyboardRemoval.type = KeyboardRemoval

  def apply(first: ReplyLine, rest: ReplyLine*): ReplyRows = ReplyRows(first, rest*)

  def apply(prefix: ReplySection, first: ReplyLine, rest: ReplyLine*): ReplyRows =
    ReplyRows(first, rest*).prepend(prefix)

  def row(first: ReplyElement, rest: ReplyElement*): ReplyRows = ReplyRows(ReplyRow.one(first).appendAll(rest))

  def section(rows: IterableOnce[ReplyLine]): ReplySection = ReplySection.from(rows)

  export ReplyRows.from
  export ReplySection.grid
