package stelegram.example

import cats.Applicative
import cats.syntax.all.*
import stelegram.api.{SendMessageRequest, TextService}
import stelegram.bot.Update
import stelegram.polling.UpdateHandler

final class EchoHandler[F[_]: Applicative](messages: TextService[F]) extends UpdateHandler[F]:
  def handle(update: Update): F[Unit] =
    update.message.filterNot(_.from.exists(_.is_bot.value)).traverse_ { message =>
      message.text.filter(_.value.nonEmpty).traverse_ { text =>
        messages.sendMessage(SendMessageRequest(
          text = text,
          chat_id = Some(message.chat.id),
          message_thread_id = message.is_topic_message.flatMap(_ => message.message_thread_id),
          direct_messages_topic_id = message.direct_messages_topic.map(_.topic_id)
        ))
      }
    }
