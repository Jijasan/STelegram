package stelegram.example.lunch

import cats.Monad
import cats.effect.Ref
import cats.syntax.all.*
import stelegram.{bot, types as nt}
import stelegram.api.messaging.delivery.interactive.domain.responses.SendPollResponse
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.syntax.*
import stelegram.polling.UpdateHandler

object PollReplies:
  final case class Sent(chat: bot.Chat, options: Vector[bot.PollOption])
  type Open = Map[nt.PollId, Sent]

/** Poll updates carry a poll ID. Remember where the bot sent each poll until it closes. */
final class PollReplies[F[_]: {Monad, TextService}](open: Ref[F, PollReplies.Open]):
  def remember(response: SendPollResponse): F[Unit] =
    response.result.content match
      case bot.MessageContent.Poll(sent) =>
        open.update(_.updated(sent.id, PollReplies.Sent(response.result.chat, sent.options)))
      case _ => ().pure[F]

  // Only confirm the private chat owner's own vote, even if somebody forwarded the poll.
  val answers: UpdateHandler[F] = UpdateHandler.onPollAnswer[F] { answer =>
    open.get.flatMap { polls =>
      polls.get(answer.pollId).filter { sent =>
        answer.voter match
          case bot.PollAnswer.Voter.User(user) => user.id.value == sent.chat.id.value
          case bot.PollAnswer.Voter.Chat(_) => false
      }.traverse_ { sent =>
        val selected = sent.options.collect {
          case option if answer.optionPersistentIds.exists(_.value == option.persistentId.value) => option.text.value
        }
        val receipt =
          if answer.optionIds.isEmpty then tg"Vote withdrawn."
          else tg"You selected " + bold"${nt.Text(selected.mkString(", "))}" + tg"."
        sent.chat.sendMessage(receipt).void
      }
    }
  }

  val closed: UpdateHandler[F] = UpdateHandler.onPoll.filter(_.isClosed.value).apply[F] { result =>
    open.modify(polls => (polls - result.id, polls.get(result.id))).flatMap(_.traverse_ { sent =>
      val totals = result.options.map(option => s"${option.text.value} — ${option.voterCount.value}").mkString("\n")
      sent.chat.sendMessage(bold"Voting closed" + tg"\n${nt.Text(result.question.value)}\n${nt.Text(totals)}").void
    })
  }
