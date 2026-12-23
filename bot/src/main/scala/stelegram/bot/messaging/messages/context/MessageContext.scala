package stelegram.bot.messaging.messages.context

import stelegram.{bot, types as nt}

/** Metadata of a Telegram message, also exposed through MessageContent. */
object MessageContext:
  export stelegram.bot.messaging.messages.context.{MessageSource as Source, Sender}

  enum Identity:

    /** Zero without an ephemeral identifier is possible for a scheduled message. */
    case Regular(id: nt.MessageId)
    case Ephemeral(id: nt.EphemeralMessageId, receiver: Option[bot.User] = None)

    def messageId: nt.MessageId = this match
      case Regular(id) => id
      case _: Ephemeral => nt.MessageId(0)

  enum GuestCaller:
    case Absent
    case User(user: bot.User)
    case Chat(chat: bot.Chat)

  /** A query identifies the chat in which a guest bot was summoned. */
  enum Guest(val guestCaller: GuestCaller):
    case Absent extends Guest(GuestCaller.Absent)
    case Query(id: nt.GuestQueryId, caller: GuestCaller = GuestCaller.Absent) extends Guest(caller)
    case Response(caller: GuestCaller.User | GuestCaller.Chat) extends Guest(caller)

    def guestQueryId: Option[nt.GuestQueryId] = this match
      case Query(id, _) => Some(id)
      case _ => None

  enum Album:
    case Single
    case Grouped(id: nt.MediaGroupId)

  enum Business:
    case Personal
    case Connected(id: nt.BusinessConnectionId, senderBot: Option[bot.User] = None)

    def connectionId: Option[nt.BusinessConnectionId] = this match
      case Personal => None
      case Connected(id, _) => Some(id)

  enum Forward:
    case Original
    case Manual(origin: bot.MessageOrigin)
    case Automatic(origin: bot.MessageOrigin)

  enum Topic:
    case General
    case Thread(id: nt.MessageThreadId)
    case Forum(id: nt.MessageThreadId)
    case Direct(topic: bot.DirectMessagesTopic)

  enum ReplyPart:
    case Whole
    case ChecklistTask(id: nt.ReplyToChecklistTaskId)
    case PollOption(id: nt.ReplyToPollOptionId)

  enum ReplyTarget:
    case NoReply
    case Story(story: bot.Story)
    case Local(message: bot.MessageContent, part: ReplyPart = ReplyPart.Whole, quote: Option[bot.TextQuote] = None)
    case External(info: bot.ExternalReplyInfo, part: ReplyPart = ReplyPart.Whole, quote: Option[bot.TextQuote] = None)

    /** Telegram can omit a deleted, unavailable or ephemeral reply target. */
    case Quoted(quote: bot.TextQuote)
    case Specific(part: ReplyPart.ChecklistTask | ReplyPart.PollOption, quote: Option[bot.TextQuote] = None)

  enum ThreadKind:
    case Discussion, Forum

  enum Conversation:
    def target: ReplyTarget

    case InChat(location: Topic = Topic.General, target: ReplyTarget = ReplyTarget.NoReply)

    /** Telegram may include the implicit thread root alongside the explicit reply. */
    case WithRoot(kind: ThreadKind, root: bot.MessageContent, target: ReplyTarget.External | ReplyTarget.Story)

    def topic: Topic = this match
      case InChat(location, _) => location
      case WithRoot(kind, root, _) =>
        val id = nt.MessageThreadId(root.messageId.value)
        kind match
          case ThreadKind.Discussion => Topic.Thread(id)
          case ThreadKind.Forum => Topic.Forum(id)

    def replyToMessage: Option[bot.MessageContent] = this match
      case InChat(_, ReplyTarget.Local(message, _, _)) => Some(message)
      case WithRoot(_, root, _) => Some(root)
      case _ => None

  enum Flag:
    case ProtectedContent, FromOffline, PaidPost

  enum Spoiler:
    case Visible, Hidden
