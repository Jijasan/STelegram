package stelegram.api.syntax.keyboards

import cats.syntax.all.*
import stelegram.{bot, types as nt}

sealed trait KeyboardLayout:
  def build: Either[IllegalArgumentException, bot.InlineKeyboardMarkup | bot.ReplyKeyboardMarkup | bot.ReplyKeyboardRemove]

object keyboard:
  def row(first: InlineKey, rest: InlineKey*): InlineRows =
    new InlineRows(Vector(first +: rest.toVector))

final class InlineRows private[keyboards] (rows: Vector[Vector[InlineKey]]) extends KeyboardLayout:
  def row(first: InlineKey, rest: InlineKey*): InlineRows =
    new InlineRows(rows :+ (first +: rest.toVector))

  def build: Either[IllegalArgumentException, bot.InlineKeyboardMarkup] =
    rows.traverse(_.traverse(_.button)).map(buttons => bot.InlineKeyboardMarkup(buttons))

object replyKeyboard:
  object remove extends KeyboardLayout:
    def build: Either[IllegalArgumentException, bot.ReplyKeyboardRemove] = Right(bot.ReplyKeyboardRemove())

  def row(first: nt.Text | bot.KeyboardButton, rest: (nt.Text | bot.KeyboardButton)*): ReplyRows =
    new ReplyRows(bot.ReplyKeyboardMarkup(Vector.empty)).row(first, rest*)

final class ReplyRows private[keyboards] (markup: bot.ReplyKeyboardMarkup) extends KeyboardLayout:
  def row(first: nt.Text | bot.KeyboardButton, rest: (nt.Text | bot.KeyboardButton)*): ReplyRows =
    val buttons = (first +: rest.toVector).map {
      case key: bot.KeyboardButton => key
      case text: nt.Text @unchecked => bot.KeyboardButton.Text(text)
    }
    new ReplyRows(markup.copy(keyboard = markup.keyboard :+ buttons))

  def resized: ReplyRows =
    new ReplyRows(markup.copy(resizeKeyboard = Some(nt.ResizeKeyboard(true))))

  def oneTime: ReplyRows =
    new ReplyRows(markup.copy(oneTimeKeyboard = Some(nt.OneTimeKeyboard(true)), isPersistent = None))

  def persistent: ReplyRows =
    new ReplyRows(markup.copy(isPersistent = Some(nt.IsPersistent(true)), oneTimeKeyboard = None))

  def selective: ReplyRows =
    new ReplyRows(markup.copy(selective = Some(nt.Selective(true))))

  def placeholder(hint: nt.InputFieldPlaceholder): ReplyRows =
    new ReplyRows(markup.copy(inputFieldPlaceholder = Some(hint)))

  def build: Either[IllegalArgumentException, bot.ReplyKeyboardMarkup] =
    markup.inputFieldPlaceholder.traverse_ { hint =>
      val length = hint.value.codePointCount(0, hint.value.length)
      Either.cond(length >= 1 && length <= 64, (),
        new IllegalArgumentException("Keyboard placeholder must be 1–64 characters"))
    }.as(markup)
