package stelegram.api.syntax

import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.types.Text

export keyboards.{keyboard, replyKeyboard, CallbackCodec, InlineKey, InlineLayout, InlineRows, Key, KeyboardLayout,
  LayoutError, Line, Menu, ReplyElement, ReplyKey, ReplyLine, ReplyRow, ReplyRows, ReplySection, Row, Section}
export keyboards.RowSyntax.*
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
