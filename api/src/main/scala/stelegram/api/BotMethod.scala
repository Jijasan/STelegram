package stelegram.api

import io.circe.{Decoder, Encoder}
import stelegram.bot.InputFile
import stelegram.types.{AttachmentName, BotMethodName, Media}

/** Associates each request with its Telegram method, response type and optional uploads. */
final class BotMethod[Q, A](
  val name: BotMethodName,
  val files: Q => Map[AttachmentName, InputFile] = (_: Q) => Map.empty
)(using val encoder: Encoder.AsObject[Q], val decoder: Decoder[A])

object BotMethod:
  private[api] def uploads(fields: (AttachmentName, Option[InputFile | Media])*): Map[AttachmentName, InputFile] =
    fields.collect { case (key, Some(file: InputFile)) => key -> file }.toMap
