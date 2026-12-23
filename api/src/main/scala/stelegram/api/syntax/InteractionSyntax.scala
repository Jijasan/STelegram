package stelegram.api.syntax

import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.types.Text

export keyboards.{keyboard, replyKeyboard, CallbackCodec, KeyboardLayout, InlineRows, ReplyRows, InlineKey, ReplyKey}
export keyboards.Buttons.*
export polls.{poll, PollDraft, Correct}
export polls.poll.correct

extension (request: SendMessageRequest)
  def withKeyboard(keys: KeyboardLayout): Either[IllegalArgumentException, SendMessageRequest] =
    keys.build.map(markup => request.copy(replyMarkup = Some(markup)))

private[syntax] def keyboardMessage(text: Text | FormattedText, keys: KeyboardLayout) =
  val request = text match
    case formatted: FormattedText => formatted.toRequest
    case plain: Text @unchecked => SendMessageRequest(plain)
  request.withKeyboard(keys)
