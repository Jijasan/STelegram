package stelegram.api

import io.circe.{Decoder, Encoder}
import stelegram.{bot, types as nt}

/** Associates each request with its Telegram method, response type and optional uploads. */
final class BotMethod[Q, A](
  val name: nt.BotMethodName,
  val files: Q => Map[nt.AttachmentName, bot.InputFile] = (_: Q) => Map.empty,
  val validate: Q => Either[IllegalArgumentException, Unit] = (_: Q) => Right(())
)(using val encoder: Encoder.AsObject[Q], val decoder: Decoder[A])

object BotMethod:
  private[api] def uploads(fields: (nt.AttachmentName, Option[bot.InputFile | nt.Media])*): Map[nt.AttachmentName, bot.InputFile] =
    fields.collect { case (key, Some(file: bot.InputFile)) => key -> file }.toMap

  // Reply and chat syntax fill in the destination after the request is built.
  private[api] def destination(
    chat: Option[nt.ChatId | nt.ChatIdString],
    ephemeral: Option[bot.EphemeralMessageParameters],
    reply: Option[bot.ReplyParameters]
  ): Either[IllegalArgumentException, Unit] =
    val callbackOnly = ephemeral.exists(_.target match
      case bot.EphemeralMessageParameters.Target.Callback(_, None, _) => true
      case _ => false
    )
    if reply.exists(_.target.isInstanceOf[bot.ReplyParameters.Target.Ephemeral]) && ephemeral.isEmpty then
      Left(new IllegalArgumentException("An ephemeral reply requires an ephemeral recipient"))
    else Either.cond(chat.isDefined || callbackOnly, (), new IllegalArgumentException("Missing destination chat"))
