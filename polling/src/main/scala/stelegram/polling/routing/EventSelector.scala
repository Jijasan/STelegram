package stelegram.polling.routing

import cats.{Applicative, Monad}
import cats.data.OptionT
import cats.mtl.Ask
import cats.syntax.all.*
import stelegram.api.syntax.CallbackCodec
import stelegram.bot.*
import stelegram.polling.{BotF, BotInfo, UpdateHandler}
import stelegram.types.{Command, Username}

/** Select a typed payload from an update before running an action. */
final class EventSelector[+A] private (private val select: Update => Option[A]):

  /** Take the first match, even if the selectors overlap. */
  infix def |[B](other: EventSelector[B]): EventSelector[A | B] =
    new EventSelector(update => select(update).orElse(other.select(update)))

  def map[B](f: A => B): EventSelector[B] =
    new EventSelector(update => select(update).map(f))

  def mapFilter[B](f: A => Option[B]): EventSelector[B] =
    new EventSelector(update => select(update).flatMap(f))

  def filter(accept: A => Boolean): EventSelector[A] =
    new EventSelector(update => select(update).filter(accept))

  def apply[F[_]: Applicative](run: A => F[Unit]): UpdateHandler[F] =
    update => OptionT(select(update).traverse(run))

object EventSelector:
  extension (queries: EventSelector[CallbackQuery])

    /** Unmatched data (including game callbacks) falls through to the next handler. */
    def decode[A: CallbackCodec as codec]: EventSelector[(CallbackQuery, A)] =
      queries.mapFilter { query =>
        query.payload match
          case CallbackQuery.Payload.Data(value) => codec.decode(value).tupleLeft(query)
          case CallbackQuery.Payload.GameShortName(_) => None
      }

  def apply[A](select: PartialFunction[UpdateEvent, A]): EventSelector[A] =
    new EventSelector(_.event.collect(select))

  extension (messages: EventSelector[MessageContent])

    /** Unknown commands and commands addressed to other bots still count as commands. */
    def noCommand[F[_]: Applicative](run: MessageContent => F[Unit]): UpdateHandler[F] =
      messages.filter(CommandInvocation.parse(_).isEmpty).apply(run)

    /** Match a leading Telegram command in text or a caption. Supply names without
      * the slash or @ prefix. Addressed commands require a matching bot username.
      */
    def command[F[_]: Monad](name: Command, username: Option[Username] = None): CommandRoute[F] =
      new CommandRoute[F](messages.select, name, target => username.exists(_.value.equalsIgnoreCase(target.value)).pure[F])

    /** Match bare commands and commands addressed to any active username returned by getMe. */
    def botCommand[F[_]: Monad](name: Command): CommandRoute[BotF[F]] =
      new CommandRoute[BotF[F]](messages.select, name, target => Ask[BotF[F], BotInfo].reader { info =>
        info.username.exists(_.value.equalsIgnoreCase(target.value)) ||
          info.activeUsernames.exists(_.value.equalsIgnoreCase(target.value))
      })
