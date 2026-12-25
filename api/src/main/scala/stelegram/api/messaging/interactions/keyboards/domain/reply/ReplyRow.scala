package stelegram.api.messaging.interactions.keyboards.domain.reply

import stelegram.bot.KeyboardButton
import stelegram.types.Text

type ReplyKey = KeyboardButton
type ReplyElement = Text | KeyboardButton
type ReplyLine = ReplyRow | ReplyElement

final class ReplyRow private (val first: KeyboardButton, val rest: Vector[KeyboardButton]):
  def size: Int = 1 + rest.size
  def toVector: Vector[KeyboardButton] = first +: rest

  def append(key: ReplyElement): ReplyRow = new ReplyRow(first, rest :+ ReplyRow.button(key))
  def appendAll(keys: IterableOnce[ReplyElement]): ReplyRow =
    new ReplyRow(first, rest ++ keys.iterator.map(ReplyRow.button))
  def ++(other: ReplyRow): ReplyRow = new ReplyRow(first, rest ++ other.toVector)

  def addWhen(condition: Boolean)(key: => ReplyElement): ReplyRow =
    if condition then append(key) else this

object ReplyRow:
  private def button(key: ReplyElement): KeyboardButton = key match
    case b: KeyboardButton => b
    case t: Text @unchecked => KeyboardButton(t)

  def one(key: ReplyElement): ReplyRow = new ReplyRow(button(key), Vector.empty)

  def from(keys: IterableOnce[ReplyElement]): Option[ReplyRow] =
    val it = keys.iterator
    it.nextOption().map(first => one(first).appendAll(it))

  private[domain] def normalize(line: ReplyLine): ReplyRow = line match
    case r: ReplyRow => r
    case b: KeyboardButton => one(b)
    case t: Text @unchecked => one(t)
