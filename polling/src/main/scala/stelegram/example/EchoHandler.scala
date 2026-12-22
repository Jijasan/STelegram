package stelegram.example

import cats.{Applicative, Monad}
import cats.syntax.all.*
import stelegram.api.syntax.*
import stelegram.api.messaging.delivery.text.TextService
import stelegram.bot.MessageContent
import stelegram.polling.{BotF, UpdateHandler}
import stelegram.polling.syntax.*
import stelegram.types.{Command, Text}

object EchoHandler:
  val incoming = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage

  def routes[F[_]: Monad](using TextService[BotF[F]]): UpdateHandler[BotF[F]] =
    val start = incoming.botCommand[F](Command("start")) { message =>
      message.reply(bold"Welcome!" + tg" Send me some text and I'll echo it.").void
    }
    val help = incoming.botCommand[F](Command("help")) { message =>
      message.reply(tg"Send any text or try " + code"/echo hello" + tg" to echo formatted text.").void
    }
    val repeat = incoming.botCommand[F](Command("echo")) { (original, args) =>
      val body = args match
        case MessageContent.Text(text, entities, _) => Some(FormattedText(text, entities))
        case media: MessageContent.Captioned => media.caption.map(c => FormattedText(Text(c.text.value), c.entities))
        case _ => None
      original.reply(body.getOrElse(tg"Try " + code"/echo hello")).void
    }
    (start |+| help |+| repeat |+| EchoHandler[BotF[F]]).ignoreSelf

  def apply[F[_]: {Applicative, TextService}]: UpdateHandler[F] =
    incoming.filter(_.text.exists(_.value.nonEmpty)).noCommand[F] { message =>
      message.text.traverse_(message.reply[F](_))
    }
