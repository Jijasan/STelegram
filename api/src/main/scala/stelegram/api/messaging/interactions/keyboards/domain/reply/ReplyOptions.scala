package stelegram.api.messaging.interactions.keyboards.domain.reply

import cats.syntax.all.*
import stelegram.{bot, types as nt}
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError

private[reply] enum DisplayMode:
  case Default, OneTime, Persistent

private[reply] final case class ReplyOptions(
  resized: Boolean = false,
  mode: DisplayMode = DisplayMode.Default,
  selective: Boolean = false,
  placeholder: Option[nt.InputFieldPlaceholder] = None
):
  def validate(rows: Vector[ReplyRow]): Either[LayoutError, bot.ReplyKeyboardMarkup] =
    placeholder.traverse_ { hint =>
      val n = hint.value.codePointCount(0, hint.value.length)
      Either.cond(n >= 1 && n <= 64, (), LayoutError.PlaceholderLength(n))
    }.map { _ =>
      bot.ReplyKeyboardMarkup(
        keyboard = rows.map(_.toVector),
        resizeKeyboard = Option.when(resized)(nt.ResizeKeyboard(true)),
        isPersistent = Option.when(mode == DisplayMode.Persistent)(nt.IsPersistent(true)),
        oneTimeKeyboard = Option.when(mode == DisplayMode.OneTime)(nt.OneTimeKeyboard(true)),
        selective = Option.when(selective)(nt.Selective(true)),
        inputFieldPlaceholder = placeholder
      )
    }
