package stelegram.api.syntax.keyboards

import java.nio.charset.StandardCharsets
import stelegram.{bot, types as nt}

final class InlineKey private[keyboards] (
  private[keyboards] val button: Either[IllegalArgumentException, bot.InlineKeyboardButton]
)

/** Existing reply-key annotations refer directly to the Bot API enum. */
type ReplyKey = bot.KeyboardButton

object Buttons:
  extension (label: nt.Text)
    def callback[A: CallbackCodec as codec](action: A): InlineKey =
      val data = codec.encode(action)
      val size = data.value.getBytes(StandardCharsets.UTF_8).length
      new InlineKey(Either.cond(
        size >= 1 && size <= 64,
        bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.CallbackData(data)),
        new IllegalArgumentException(s"callback_data must be 1–64 UTF-8 bytes, got $size")
      ))

    def url(target: nt.Url): InlineKey =
      new InlineKey(Right(bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.Url(target))))

    def copyText(value: nt.Text): InlineKey =
      val length = value.value.codePointCount(0, value.value.length)
      new InlineKey(Either.cond(
        length >= 1 && length <= 256,
        bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.CopyText(bot.CopyTextButton(value))),
        new IllegalArgumentException("Clipboard text must be 1–256 characters")
      ))

    def login(target: bot.LoginUrl): InlineKey =
      new InlineKey(Right(bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.LoginUrl(target))))

    def webApp(app: bot.WebAppInfo): InlineKey =
      new InlineKey(Right(bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.WebApp(app))))

    def switchInline(query: nt.SwitchInlineQuery): InlineKey =
      new InlineKey(Right(bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.SwitchInlineQuery(query))))

    def switchInlineHere(query: nt.SwitchInlineQueryCurrentChat): InlineKey =
      new InlineKey(Right(bot.InlineKeyboardButton(label, bot.InlineKeyboardButton.Action.SwitchInlineQueryCurrentChat(query))))

    def requestContact: bot.KeyboardButton = bot.KeyboardButton.RequestContact(label)

    def requestLocation: bot.KeyboardButton = bot.KeyboardButton.RequestLocation(label)

    def requestPoll: bot.KeyboardButton = bot.KeyboardButton.RequestPoll(label)

    def requestPoll(kind: bot.KeyboardButtonPollType): bot.KeyboardButton =
      bot.KeyboardButton.RequestPoll(label, kind)

    def requestUsers(users: bot.KeyboardButtonRequestUsers): bot.KeyboardButton =
      bot.KeyboardButton.RequestUsers(label, users)

    def requestChat(chat: bot.KeyboardButtonRequestChat): bot.KeyboardButton =
      bot.KeyboardButton.RequestChat(label, chat)

    def requestManagedBot(settings: bot.KeyboardButtonRequestManagedBot): bot.KeyboardButton =
      bot.KeyboardButton.RequestManagedBot(label, settings)

    def requestWebApp(app: bot.WebAppInfo): bot.KeyboardButton = bot.KeyboardButton.WebApp(label, app)
