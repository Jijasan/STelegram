package stelegram.api.syntax

import cats.syntax.apply.*
import io.scalaland.chimney.dsl.*
import stelegram.api.messaging.interactions.chatactions.ChatActionsService
import stelegram.api.messaging.interactions.chatactions.domain.requests.SetMessageReactionRequest
import stelegram.api.messaging.interactions.chatactions.domain.responses.SetMessageReactionResponse
import stelegram.api.messaging.delivery.forwarding.ForwardingService
import stelegram.api.messaging.delivery.forwarding.domain.requests.{CopyMessageRequest, ForwardMessageRequest}
import stelegram.api.messaging.delivery.forwarding.domain.responses.{CopyMessageResponse, ForwardMessageResponse}
import stelegram.api.messaging.interactions.pinnedmessages.PinnedMessagesService
import stelegram.api.messaging.interactions.pinnedmessages.domain.requests.{PinChatMessageRequest, UnpinChatMessageRequest}
import stelegram.api.messaging.interactions.pinnedmessages.domain.responses.{PinChatMessageResponse, UnpinChatMessageResponse}
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.api.messaging.delivery.text.domain.responses.SendMessageResponse
import stelegram.bot.{EphemeralMessageParameters, MessageContent, ReactionTypeCustomEmoji, ReactionTypeEmoji, ReplyParameters}
import stelegram.types.{ChatId, ChatIdString, Emoji, ReceiverUserId, Text}

extension (message: MessageContent)
  def reply[F[_]: TextService](text: Text): F[SendMessageResponse] =
    message.reply(SendMessageRequest(text))

  def reply[F[_]: TextService](text: FormattedText): F[SendMessageResponse] =
    message.reply(text.toRequest)

  /** Keep formatting and quote options, taking the destination and reply target from this message. */
  def reply[F[_]: TextService](request: SendMessageRequest): F[SendMessageResponse] =
    val target = request.reply_parameters.getOrElse(ReplyParameters()).copy(
      chat_id = None,
      message_id = Option.when(message.ephemeral_message_id.isEmpty)(message.message_id),
      ephemeral_message_id = message.ephemeral_message_id
    )
    val ephemeral = message.ephemeral_message_id.map { _ =>
      val recipient = message.from.filterNot(_.is_bot.value).orElse(message.receiver_user)
      EphemeralMessageParameters(receiver_user_id = recipient.map(user => ReceiverUserId(user.id.value)))
    }
    TextService[F].sendMessage(request.copy(
      chat_id = Some(message.chat.id),
      business_connection_id = message.business_connection_id,
      message_thread_id = message.is_topic_message *> message.message_thread_id,
      direct_messages_topic_id = message.direct_messages_topic.map(_.topic_id),
      ephemeral_message_parameters = ephemeral.orElse(request.ephemeral_message_parameters),
      reply_parameters = Some(target)
    ))

  def forwardTo[F[_]: ForwardingService](chat: ChatId | ChatIdString): F[ForwardMessageResponse] =
    ForwardingService[F].forwardMessage(ForwardMessageRequest(chat, message.chat.id, message.message_id))

  def copyTo[F[_]: ForwardingService](chat: ChatId | ChatIdString): F[CopyMessageResponse] =
    ForwardingService[F].copyMessage(CopyMessageRequest(chat, message.chat.id, message.message_id))

  def pin[F[_]: PinnedMessagesService]: F[PinChatMessageResponse] =
    PinnedMessagesService[F].pinChatMessage(
      message.into[PinChatMessageRequest]
        .withFieldComputed(_.chat_id, _.chat.id)
        .enableDefaultValues
        .transform
    )

  def unpin[F[_]: PinnedMessagesService]: F[UnpinChatMessageResponse] =
    PinnedMessagesService[F].unpinChatMessage(
      message.into[UnpinChatMessageRequest]
        .withFieldComputed(_.chat_id, _.chat.id)
        .transform
    )

  def react[F[_]: ChatActionsService](emoji: Emoji): F[SetMessageReactionResponse] =
    message.react(ReactionTypeEmoji(emoji = emoji))

  def react[F[_]: ChatActionsService](reaction: ReactionTypeEmoji | ReactionTypeCustomEmoji): F[SetMessageReactionResponse] =
    ChatActionsService[F].setMessageReaction(SetMessageReactionRequest(message.chat.id, message.message_id, Vector(reaction)))

  def clearReaction[F[_]: ChatActionsService]: F[SetMessageReactionResponse] =
    ChatActionsService[F].setMessageReaction(SetMessageReactionRequest(message.chat.id, message.message_id, Vector.empty))
