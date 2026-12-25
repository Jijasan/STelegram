package stelegram.api.messaging.interactions.keyboards.domain.inline

import java.nio.charset.StandardCharsets
import stelegram.{bot, types as nt}
import stelegram.api.messaging.interactions.keyboards.domain.callback.CallbackCodec
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError
import stelegram.bot.InlineKeyboardButton.Action

/** Passive keys have type Key[Nothing], so they fit every callback protocol. */
sealed abstract class Key[+A] private (
  val label: nt.Text,
  val icon: Option[nt.IconCustomEmojiId],
  val style: Option[bot.KeyboardButton.Style]
):
  def withIcon(id: nt.IconCustomEmojiId): Key[A]
  def withStyle(value: bot.KeyboardButton.Style): Key[A]

  private[domain] def render[B >: A](codec: CallbackCodec[B]): Either[LayoutError, bot.InlineKeyboardButton]
  private[domain] def legacy: Either[LayoutError, bot.InlineKeyboardButton]

  protected final def button(action: Action): bot.InlineKeyboardButton =
    bot.InlineKeyboardButton(label, action, icon, style.map(_.value))

object Key:
  private final class Callback[A](text: nt.Text, action: A, fallback: CallbackCodec[A],
    id: Option[nt.IconCustomEmojiId], color: Option[bot.KeyboardButton.Style]) extends Key[A](text, id, color):

    def withIcon(value: nt.IconCustomEmojiId): Key[A] = new Callback(label, action, fallback, Some(value), style)
    def withStyle(value: bot.KeyboardButton.Style): Key[A] = new Callback(label, action, fallback, icon, Some(value))

    def render[B >: A](codec: CallbackCodec[B]): Either[LayoutError, bot.InlineKeyboardButton] =
      val data = codec.encode(action)
      val bytes = data.value.getBytes(StandardCharsets.UTF_8).length
      Either.cond(bytes >= 1 && bytes <= 64, button(Action.CallbackData(data)), LayoutError.CallbackSize(bytes))

    def legacy: Either[LayoutError, bot.InlineKeyboardButton] = render(fallback)

  private final class Passive(text: nt.Text, action: Either[LayoutError, Action],
    id: Option[nt.IconCustomEmojiId], color: Option[bot.KeyboardButton.Style]) extends Key[Nothing](text, id, color):

    def withIcon(value: nt.IconCustomEmojiId): Key[Nothing] = new Passive(label, action, Some(value), style)
    def withStyle(value: bot.KeyboardButton.Style): Key[Nothing] = new Passive(label, action, icon, Some(value))
    def render[B](codec: CallbackCodec[B]): Either[LayoutError, bot.InlineKeyboardButton] = legacy
    def legacy: Either[LayoutError, bot.InlineKeyboardButton] = action.map(button)

  def callback[A](label: nt.Text, action: A)(using codec: CallbackCodec[A]): Key[A] =
    new Callback(label, action, codec, None, None)

  private def passive(label: nt.Text, action: Action): Key[Nothing] =
    new Passive(label, Right(action), None, None)

  def url(label: nt.Text, target: nt.Url): Key[Nothing] = passive(label, Action.Url(target))
  def login(label: nt.Text, target: bot.LoginUrl): Key[Nothing] = passive(label, Action.LoginUrl(target))
  def webApp(label: nt.Text, app: bot.WebAppInfo): Key[Nothing] = passive(label, Action.WebApp(app))
  def switchInline(label: nt.Text, query: nt.SwitchInlineQuery): Key[Nothing] =
    passive(label, Action.SwitchInlineQuery(query))
  def switchInlineHere(label: nt.Text, query: nt.SwitchInlineQueryCurrentChat): Key[Nothing] =
    passive(label, Action.SwitchInlineQueryCurrentChat(query))
  def switchInlineChosen(label: nt.Text, target: bot.SwitchInlineQueryChosenChat): Key[Nothing] =
    passive(label, Action.SwitchInlineQueryChosenChat(target))
  def disabled(label: nt.Text, settings: bot.DisabledButton): Key[Nothing] =
    passive(label, Action.Disabled(settings))

  def copyText(label: nt.Text, value: nt.Text): Key[Nothing] =
    val n = value.value.codePointCount(0, value.value.length)
    val action = Either.cond(n >= 1 && n <= 256, Action.CopyText(bot.CopyTextButton(value)), LayoutError.CopyTextLength(n))
    new Passive(label, action, None, None)

type InlineKey = Key[?]
