package stelegram.bot

import stelegram.types as nt

/** Caption position and formatting travel with the caption text. */
enum InputCaption:
  case Omitted
  case Below(text: nt.Caption, format: TextFormat[nt.ParseMode] = TextFormat.Plain)
  case Above(text: nt.Caption, format: TextFormat[nt.ParseMode] = TextFormat.Plain)

  private[stelegram] def content: Option[nt.Caption] = this match
    case Omitted => None
    case Below(text, _) => Some(text)
    case Above(text, _) => Some(text)

  private[stelegram] def formatting: TextFormat[nt.ParseMode] = this match
    case Omitted => TextFormat.Plain
    case Below(_, format) => format
    case Above(_, format) => format

  private[stelegram] def above: Option[nt.ShowCaptionAboveMedia] = this match
    case Above(_, _) => Some(nt.ShowCaptionAboveMedia(true))
    case _ => None
