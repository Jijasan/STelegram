package stelegram.bot

import stelegram.types as nt

/** Destination within a chat. */
enum DeliveryTopic:
  case Default
  case Forum(id: nt.MessageThreadId)
  case Direct(id: nt.TopicId)

  private[stelegram] def threadId: Option[nt.MessageThreadId] = this match
    case Forum(id) => Some(id)
    case _ => None

  private[stelegram] def directId: Option[nt.TopicId] = this match
    case Direct(id) => Some(id)
    case _ => None
