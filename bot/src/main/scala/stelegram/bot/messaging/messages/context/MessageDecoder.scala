package stelegram.bot.messaging.messages.context

import io.scalaland.chimney.dsl.*
import stelegram.bot.messaging.messages.{MessageContent, TelegramMessage}
import stelegram.bot.messaging.messages.context.MessageContext.*

private[messages] object MessageDecoder:
  def decode(header: TelegramMessage, content: MessageContent.Data): Either[String, MessageContent] =
    for
      id <- identity(header)
      caller <- guestCaller(header)
      connection <- business(header)
      forwarding <- forward(header)
      topic <- messageTopic(header)
      conversation <- reply(header, topic)
    yield header.into[MessageContent]
      .withFieldConst(_.identity, id)
      .withFieldConst(_.guestCaller, caller)
      .withFieldConst(_.business, connection)
      .withFieldConst(_.forward, forwarding)
      .withFieldConst(_.conversation, conversation)
      .withFieldConst(_.flags, flags(header))
      .withFieldConst(_.content, content)
      .transform

  private def identity(m: TelegramMessage): Either[String, Identity] =
    (m.ephemeralMessageId, m.receiverUser) match
      case (None, None) => Right(Identity.Regular(m.messageId))
      case (None, Some(_)) => Left("receiver_user requires ephemeral_message_id")
      case (Some(id), receiver) if m.messageId.value == 0 => Right(Identity.Ephemeral(id, receiver))
      case _ => Left("An ephemeral message requires message_id 0")

  private def guestCaller(m: TelegramMessage): Either[String, GuestCaller] =
    (m.guestBotCallerUser, m.guestBotCallerChat) match
      case (None, None) => Right(GuestCaller.Absent)
      case (Some(user), None) => Right(GuestCaller.User(user))
      case (None, Some(chat)) => Right(GuestCaller.Chat(chat))
      case _ => Left("Conflicting guest bot callers")

  private def business(m: TelegramMessage): Either[String, Business] =
    (m.businessConnectionId, m.senderBusinessBot) match
      case (None, None) => Right(Business.Personal)
      case (Some(id), sender) => Right(Business.Connected(id, sender))
      case _ => Left("sender_business_bot requires business_connection_id")

  private def forward(m: TelegramMessage): Either[String, Forward] =
    (m.forwardOrigin, m.isAutomaticForward) match
      case (None, None) => Right(Forward.Original)
      case (Some(origin), None) => Right(Forward.Manual(origin))
      case (Some(origin), Some(_)) => Right(Forward.Automatic(origin))
      case _ => Left("is_automatic_forward requires forward_origin")

  private def messageTopic(m: TelegramMessage): Either[String, Topic] =
    (m.messageThreadId, m.isTopicMessage, m.directMessagesTopic) match
      case (None, None, None) => Right(Topic.General)
      case (Some(id), None, None) => Right(Topic.Thread(id))
      case (Some(id), Some(_), None) => Right(Topic.Forum(id))
      case (None, None, Some(topic)) => Right(Topic.Direct(topic))
      case _ => Left("Invalid combination of message_thread_id, is_topic_message and direct_messages_topic")

  private def reply(m: TelegramMessage, topic: Topic): Either[String, Conversation] =
    def withRoot(target: ReplyTarget.Story | ReplyTarget.External): Either[String, Conversation] =
      (topic, m.replyToMessage) match
        case (_, None) => Right(Conversation.InChat(topic, target))
        case (Topic.Thread(id), Some(root)) if id.value == root.messageId.value =>
          Right(Conversation.WithRoot(ThreadKind.Discussion, root, target))
        case (Topic.Forum(id), Some(root)) if id.value == root.messageId.value =>
          Right(Conversation.WithRoot(ThreadKind.Forum, root, target))
        case _ => Left("Only an implicit thread root can accompany an external or story reply")

    val part = (m.replyToChecklistTaskId, m.replyToPollOptionId) match
      case (None, None) => Right(ReplyPart.Whole)
      case (Some(id), None) => Right(ReplyPart.ChecklistTask(id))
      case (None, Some(id)) => Right(ReplyPart.PollOption(id))
      case _ => Left("Conflicting checklist and poll reply targets")

    part.flatMap { selected =>
      (m.replyToStory, m.externalReply) match
        case (Some(story), None) if selected == ReplyPart.Whole && m.quote.isEmpty =>
          withRoot(ReplyTarget.Story(story))
        case (Some(_), _) => Left("A story reply cannot include message reply details")
        case (_, Some(info)) => withRoot(ReplyTarget.External(info, selected, m.quote))
        case _ =>
          val target = (m.replyToMessage, selected) match
            case (Some(message), _) => ReplyTarget.Local(message, selected, m.quote)
            case (_, ReplyPart.Whole) => m.quote.fold[ReplyTarget](ReplyTarget.NoReply)(ReplyTarget.Quoted(_))
            case (_, task: ReplyPart.ChecklistTask) => ReplyTarget.Specific(task, m.quote)
            case (_, option: ReplyPart.PollOption) => ReplyTarget.Specific(option, m.quote)
          Right(Conversation.InChat(topic, target))
    }

  private def flags(m: TelegramMessage): Set[Flag] =
    Set(
      m.hasProtectedContent.map(_ => Flag.ProtectedContent),
      m.isFromOffline.map(_ => Flag.FromOffline),
      m.isPaidPost.map(_ => Flag.PaidPost)
    ).flatten
