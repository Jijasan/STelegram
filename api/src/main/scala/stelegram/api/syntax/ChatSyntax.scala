package stelegram.api.syntax

import cats.MonadThrow
import cats.syntax.all.*
import stelegram.api.messaging.delivery.interactive.InteractiveService
import stelegram.api.messaging.delivery.interactive.domain.responses.SendPollResponse
import stelegram.api.messaging.interactions.chatactions.ChatActionsService
import stelegram.api.messaging.interactions.chatactions.domain.requests.SendChatActionRequest
import stelegram.api.messaging.interactions.chatactions.domain.responses.SendChatActionResponse
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.api.messaging.delivery.text.domain.responses.SendMessageResponse
import stelegram.bot.Chat
import stelegram.types.{ChatAction, Text}

extension (chat: Chat)
  def sendMessage[F[_]: TextService](text: Text): F[SendMessageResponse] =
    chat.sendMessage(SendMessageRequest(text))

  def sendMessage[F[_]: TextService](text: FormattedText): F[SendMessageResponse] =
    chat.sendMessage(text.toRequest)

  def sendMessage[F[_]: {MonadThrow, TextService}](text: Text | FormattedText, keys: KeyboardLayout): F[SendMessageResponse] =
    keyboardMessage(text, keys).liftTo[F].flatMap(chat.sendMessage[F](_))

  def sendPoll[F[_]: {MonadThrow, InteractiveService}](draft: PollDraft): F[SendPollResponse] =
    draft.toRequest(chat.id).liftTo[F].flatMap(InteractiveService[F].sendPoll)

  def sendMessage[F[_]: TextService](request: SendMessageRequest): F[SendMessageResponse] =
    TextService[F].sendMessage(request.copy(chatId = Some(chat.id)))

  def typing[F[_]: ChatActionsService]: F[SendChatActionResponse] =
    ChatActionsService[F].sendChatAction(SendChatActionRequest(chat.id, ChatAction("typing")))
