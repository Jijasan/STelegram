package stelegram.api.syntax

import cats.MonadThrow
import cats.syntax.all.*
import stelegram.api.messaging.delivery.interactive.InteractiveService
import stelegram.api.messaging.delivery.interactive.domain.responses.SendPollResponse
import stelegram.{bot, types as nt}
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

extension (message: bot.MessageContent)
  def reply[F[_]: TextService](text: nt.Text): F[SendMessageResponse] =
    message.reply(SendMessageRequest(text))

  def reply[F[_]: TextService](text: FormattedText): F[SendMessageResponse] =
    message.reply(text.toRequest)

  def reply[F[_]: {MonadThrow, TextService}](text: nt.Text | FormattedText, keys: KeyboardLayout): F[SendMessageResponse] =
    keyboardMessage(text, keys).liftTo[F].flatMap(message.reply[F](_))

  def reply[F[_]: {MonadThrow, InteractiveService}](draft: PollDraft): F[SendPollResponse] =
    import bot.MessageContent.{Identity, Topic}

    val request = (message.identity, message.topic) match
      case (Identity.Ephemeral(_, _), _) | (_, Topic.Direct(_)) =>
        Left(new IllegalArgumentException("sendPoll cannot target ephemeral messages or direct message topics"))
      case (Identity.Regular(id), topic) =>
        val thread = topic match
          case Topic.Forum(threadId) => Some(threadId)
          case _ => None
        draft.toRequest(message.chat.id).map(_.copy(
          businessConnectionId = message.businessConnectionId,
          messageThreadId = thread,
          replyParameters = Some(bot.ReplyParameters(messageId = Some(id)))
        ))
    request.liftTo[F].flatMap(InteractiveService[F].sendPoll)

  /** Keep formatting and quote options, taking the destination and reply target from this message. */
  def reply[F[_]: TextService](request: SendMessageRequest): F[SendMessageResponse] =
    import bot.MessageContent.{Identity, Topic}

    val reply = request.replyParameters.getOrElse(bot.ReplyParameters())
    val (target, ephemeral) = message.identity match
      case Identity.Regular(id) =>
        (reply.copy(chatId = None, messageId = Some(id), ephemeralMessageId = None), request.ephemeralMessageParameters)
      case Identity.Ephemeral(id, receiver) =>
        val recipient = message.from.filterNot(_.isBot.value).orElse(receiver)
        val params = bot.EphemeralMessageParameters(receiverUserId = recipient.map(user => nt.ReceiverUserId(user.id.value)))
        (reply.copy(chatId = None, messageId = None, ephemeralMessageId = Some(id)), Some(params))
    val (threadId, directId) = message.topic match
      case Topic.Forum(id) => (Some(id), None)
      case Topic.Direct(topic) => (None, Some(topic.topicId))
      case _ => (None, None)
    TextService[F].sendMessage(request.copy(
      chatId = Some(message.chat.id),
      businessConnectionId = message.businessConnectionId,
      messageThreadId = threadId,
      directMessagesTopicId = directId,
      ephemeralMessageParameters = ephemeral,
      replyParameters = Some(target)
    ))

  def forwardTo[F[_]: ForwardingService](chat: nt.ChatId | nt.ChatIdString): F[ForwardMessageResponse] =
    ForwardingService[F].forwardMessage(ForwardMessageRequest(chat, message.chat.id, message.messageId))

  def copyTo[F[_]: ForwardingService](chat: nt.ChatId | nt.ChatIdString): F[CopyMessageResponse] =
    ForwardingService[F].copyMessage(CopyMessageRequest(chat, message.chat.id, message.messageId))

  def pin[F[_]: PinnedMessagesService]: F[PinChatMessageResponse] =
    PinnedMessagesService[F].pinChatMessage(
      message.into[PinChatMessageRequest]
        .enableMethodAccessors
        .withFieldComputed(_.chatId, _.chat.id)
        .enableDefaultValues
        .transform
    )

  def unpin[F[_]: PinnedMessagesService]: F[UnpinChatMessageResponse] =
    PinnedMessagesService[F].unpinChatMessage(
      message.into[UnpinChatMessageRequest]
        .enableMethodAccessors
        .withFieldComputed(_.chatId, _.chat.id)
        .transform
    )

  def react[F[_]: ChatActionsService](emoji: nt.Emoji): F[SetMessageReactionResponse] =
    message.react(bot.ReactionTypeEmoji(emoji = emoji))

  def react[F[_]: ChatActionsService](reaction: bot.ReactionTypeEmoji | bot.ReactionTypeCustomEmoji): F[SetMessageReactionResponse] =
    ChatActionsService[F].setMessageReaction(SetMessageReactionRequest(message.chat.id, message.messageId, Vector(reaction)))

  def clearReaction[F[_]: ChatActionsService]: F[SetMessageReactionResponse] =
    ChatActionsService[F].setMessageReaction(SetMessageReactionRequest(message.chat.id, message.messageId, Vector.empty))
