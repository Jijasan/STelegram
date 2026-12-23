package stelegram.bot.messaging.messages.context

import stelegram.bot

/** Telegram can include a compatibility user alongside the chat that actually sent a message. */
enum Sender:
  case Unknown
  case User(value: bot.User)
  case Chat(value: bot.Chat, compatibilityUser: Option[bot.User] = None)

  def user: Option[bot.User] = this match
    case User(value) => Some(value)
    case _ => None

  def from: Option[bot.User] = this match
    case Chat(_, compatibilityUser) => compatibilityUser
    case _ => user

  def senderChat: Option[bot.Chat] = this match
    case Chat(value, _) => Some(value)
    case _ => None

object Sender:
  private[messages] def apply(from: Option[bot.User], senderChat: Option[bot.Chat]): Sender =
    senderChat.fold(from.fold[Sender](Unknown)(User(_)))(Chat(_, from))
