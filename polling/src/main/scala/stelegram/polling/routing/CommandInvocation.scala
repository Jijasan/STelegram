package stelegram.polling.routing

import cats.Eval
import stelegram.bot.{MessageContent, MessageEntity}
import stelegram.types.{Caption, Command, Length, Offset, Text, Username}

private[routing] final case class CommandInvocation(
  name: Command,
  target: Option[Username],
  original: MessageContent,
  arguments: Eval[MessageContent.Data]
)

private[routing] object CommandInvocation:
  def parse(message: MessageContent): Option[CommandInvocation] =
    def leading(text: String, entities: Vector[MessageEntity])(
      replace: (Option[String], Vector[MessageEntity]) => MessageContent.Data
    ): Option[CommandInvocation] =
      for
        entity <- entities.find(e => e.offset.value == 0 && e.`type`.value == "bot_command")
        length = entity.length.value
        if length > 1 && length <= text.length && text.startsWith("/")
        (name, suffix) = text.substring(1, length.toInt).span(_ != '@')
        if name.nonEmpty
      yield CommandInvocation(Command(name), Option.when(suffix.nonEmpty)(Username(suffix.tail)), message, Eval.later {
        val rest = text.drop(length.toInt).dropWhile(_.isWhitespace)
        replace(Option.when(rest.nonEmpty)(rest), rebase(entities, text.length - rest.length))
      })

    message.content match
      case text @ MessageContent.Text(value, spans, _) =>
        leading(value.value, spans) { (rest, entities) =>
          rest.fold[MessageContent.Data](MessageContent.Empty)(s => text.copy(value = Text(s), entities = entities))
        }
      case media: MessageContent.Captioned =>
        media.caption.flatMap { caption =>
          leading(caption.text.value, caption.entities) { (rest, entities) =>
            media.withCaption(rest.map(Caption(_)), entities)
          }
        }
      case _ => None

  // String indices and Telegram entity offsets both count UTF-16 code units.
  private def rebase(entities: Vector[MessageEntity], removed: Int): Vector[MessageEntity] =
    entities.flatMap { entity =>
      val start = entity.offset.value - removed
      val length = entity.length.value + start.min(0L)
      Option.when(length > 0)(entity.copy(offset = Offset(start.max(0L)), length = Length(length)))
    }
