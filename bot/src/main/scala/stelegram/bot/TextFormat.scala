package stelegram.bot

/** Choose how Telegram should interpret a text, title, caption or quote. */
enum TextFormat[+Mode]:
  case Plain
  case Parsed(mode: Mode)
  case Entities(values: Vector[MessageEntity])

  private[stelegram] def parseMode: Option[Mode] = this match
    case Parsed(mode) => Some(mode)
    case _ => None

  private[stelegram] def entities: Vector[MessageEntity] = this match
    case Entities(values) => values
    case _ => Vector.empty
