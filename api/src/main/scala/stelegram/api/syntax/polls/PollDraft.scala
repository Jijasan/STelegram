package stelegram.api.syntax.polls

import cats.syntax.all.*
import stelegram.{bot, types as nt}
import stelegram.api.messaging.delivery.interactive.domain.requests.SendPollRequest
import stelegram.api.syntax.keyboards.KeyboardLayout

final case class Correct private[polls] (text: nt.Text)

object poll:
  extension (answer: nt.Text)
    def correct: Correct = Correct(answer)

  def apply(question: nt.Question, first: nt.Text, rest: nt.Text*): PollDraft =
    PollDraft(question, first +: rest.toVector, Mode.Regular)

  def quiz(question: nt.Question, first: nt.Text | Correct, rest: (nt.Text | Correct)*): PollDraft =
    makeQuiz(question, None, first +: rest.toVector)

  def quiz(question: nt.Question, explanation: nt.Explanation, first: nt.Text | Correct, rest: (nt.Text | Correct)*): PollDraft =
    makeQuiz(question, Some(explanation), first +: rest.toVector)

  private def makeQuiz(question: nt.Question, explanation: Option[nt.Explanation], answers: Vector[nt.Text | Correct]): PollDraft =
    val ids = answers.zipWithIndex.collect { case (_: Correct, i) => nt.CorrectOptionIds(i.toLong) }
    val options = answers.map {
      case Correct(text) => text
      case text: nt.Text @unchecked => text
    }
    PollDraft(question, options, Mode.Quiz(ids, explanation), multiple = ids.size > 1)

private[polls] enum Mode:
  case Regular
  case Quiz(ids: Vector[nt.CorrectOptionIds], explanation: Option[nt.Explanation])

/** A native Telegram poll. Building and validating it never sends a request. */
final case class PollDraft private[polls] (
  question: nt.Question,
  options: Vector[nt.Text],
  private val mode: Mode,
  private val anonymous: Boolean = true,
  private val multiple: Boolean = false,
  private val shuffled: Boolean = false,
  private val period: Option[nt.OpenPeriod] = None,
  private val layout: Option[KeyboardLayout] = None
):
  def publicVotes: PollDraft = copy(anonymous = false)
  def multipleAnswers: PollDraft = copy(multiple = true)
  def shuffle: PollDraft = copy(shuffled = true)
  def openFor(duration: nt.OpenPeriod): PollDraft = copy(period = Some(duration))
  def withKeyboard(keys: KeyboardLayout): PollDraft = copy(layout = Some(keys))

  def toRequest(chatId: nt.ChatId | nt.ChatIdString): Either[IllegalArgumentException, SendPollRequest] =
    def check(valid: Boolean, reason: => String) = Either.cond(valid, (), new IllegalArgumentException(reason))
    def size(value: String) = value.codePointCount(0, value.length)

    for
      _ <- check((1 to 300).contains(size(question.value)), "Poll question must be 1–300 characters")
      _ <- check((1 to 12).contains(options.size), "Poll must have 1–12 options")
      _ <- options.zipWithIndex.traverse_ { (option, i) =>
        check((1 to 100).contains(size(option.value)), s"Poll option ${i + 1} must be 1–100 characters")
      }
      _ <- period.traverse_(p => check(p.value >= 5 && p.value <= 2628000, "Poll duration must be 5–2628000 seconds"))
      markup <- layout.traverse(_.build)
      request = SendPollRequest(
        chatId, question, options.map(text => bot.InputPollOption(text)),
        isAnonymous = Option.unless(anonymous)(nt.IsAnonymous(false)),
        allowsMultipleAnswers = Option.when(multiple)(nt.AllowsMultipleAnswers(true)),
        shuffleOptions = Option.when(shuffled)(nt.ShuffleOptions(true)),
        deadline = period.fold[SendPollRequest.Deadline](SendPollRequest.Deadline.Open)(SendPollRequest.Deadline.After(_)),
        replyMarkup = markup
      )
      result <- mode match
        case Mode.Regular => Right(request)
        case Mode.Quiz(ids, explanation) =>
          for
            _ <- check(ids.nonEmpty, "A quiz needs at least one .correct answer")
            _ <- explanation.traverse_(e => check(size(e.value) <= 200 && e.value.count(_ == '\n') <= 2,
              "Quiz explanation allows up to 200 characters and two line breaks"))
          yield request.copy(kind = SendPollRequest.Kind.Quiz(ids, explanation))
    yield result
