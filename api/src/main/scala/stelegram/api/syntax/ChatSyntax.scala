package stelegram.api.syntax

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

  def sendMessage[F[_]: TextService](request: SendMessageRequest): F[SendMessageResponse] =
    TextService[F].sendMessage(request.copy(chat_id = Some(chat.id)))

  def typing[F[_]: ChatActionsService]: F[SendChatActionResponse] =
    ChatActionsService[F].sendChatAction(SendChatActionRequest(chat.id, ChatAction("typing")))
