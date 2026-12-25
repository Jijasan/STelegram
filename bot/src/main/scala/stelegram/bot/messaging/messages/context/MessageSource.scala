package stelegram.bot.messaging.messages.context

import stelegram.{bot, types as nt}

/** Extra sender and presentation fields depend on the receiving chat. */
enum MessageSource(val chat: bot.Chat, val sender: Sender):
  case Ordinary(room: bot.Chat, author: Sender = Sender.Unknown) extends MessageSource(room, author)
  case PrivateEffect(id: nt.ChatId, profile: bot.Chat.Kind.Private, author: Sender, effect: nt.EffectId)
    extends MessageSource(bot.Chat(id, profile), author)
  case SignedPost(id: nt.ChatId, profile: bot.Chat.Kind.Channel, author: Sender, signature: nt.AuthorSignature)
    extends MessageSource(bot.Chat(id, profile), author)
  case AnonymousGroup(id: nt.ChatId, profile: bot.Chat.Kind.Group, author: Sender.Chat, signature: nt.AuthorSignature)
    extends MessageSource(bot.Chat(id, profile), author)
  case Supergroup(id: nt.ChatId, profile: bot.Chat.Kind.Supergroup, member: MessageSource.Member)
    extends MessageSource(bot.Chat(id, profile), member.sender)
  case SuggestedPost(id: nt.ChatId, profile: bot.Chat.Kind.Supergroup, author: Sender, info: bot.messaging.messages.posts.SuggestedPostInfo)
    extends MessageSource(bot.Chat(id, profile.copy(isDirectMessages = Some(true))), author)

  def senderTag: Option[nt.SenderTag] = this match
    case Supergroup(_, _, member) => member.tag
    case _ => None

  def senderBoostCount: Option[nt.SenderBoostCount] = this match
    case Supergroup(_, _, MessageSource.Member.Boosted(_, count, _)) => Some(count)
    case _ => None

  def authorSignature: Option[nt.AuthorSignature] = this match
    case SignedPost(_, _, _, signature) => Some(signature)
    case AnonymousGroup(_, _, _, signature) => Some(signature)
    case Supergroup(_, _, MessageSource.Member.Anonymous(_, signature, _)) => Some(signature)
    case _ => None

  def suggestedPostInfo: Option[bot.messaging.messages.posts.SuggestedPostInfo] = this match
    case SuggestedPost(_, _, _, info) => Some(info)
    case _ => None

  def effectId: Option[nt.EffectId] = this match
    case PrivateEffect(_, _, _, id) => Some(id)
    case _ => None

object MessageSource:
  enum Member(val sender: Sender, val tag: Option[nt.SenderTag]):
    case Tagged(author: Sender, label: nt.SenderTag) extends Member(author, Some(label))
    case Boosted(author: Sender.User, count: nt.SenderBoostCount, label: Option[nt.SenderTag] = None)
      extends Member(author, label)
    case Anonymous(author: Sender.Chat, signature: nt.AuthorSignature, label: Option[nt.SenderTag] = None)
      extends Member(author, label)
