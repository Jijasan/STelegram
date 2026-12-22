package stelegram.polling

import cats.{Applicative, FlatMap, Functor, Monad, Monoid}
import cats.data.OptionT
import cats.syntax.all.*
import stelegram.bot.{MessageContent, Update, UpdateEvent}
import stelegram.polling.routing.CommandRoute
import stelegram.types.{Command, Username}

/** The first handler to accept the update wins. Failures in F propagate. */
trait UpdateHandler[F[_]]:
  /** None declines the update. Some(()) accepts it, including successful no-ops. */
  def run(update: Update): OptionT[F, Unit]

  /** At the polling boundary an unhandled update needs no action. */
  final def handle(update: Update)(using Functor[F]): F[Unit] = run(update).value.void

  /** Wrap the routing result without evaluating the action before it is needed. */
  final def map[G[_]](wrap: (Update, => OptionT[F, Unit]) => OptionT[G, Unit]): UpdateHandler[G] =
    update => wrap(update, run(update))

  final def filter(accept: Update => Boolean)(using Applicative[F]): UpdateHandler[F] =
    map((update, action) => if accept(update) then action else OptionT.none)

  final def filterNot(reject: Update => Boolean)(using Applicative[F]): UpdateHandler[F] =
    filter(update => !reject(update))

  final def orElse(next: => UpdateHandler[F])(using Monad[F]): UpdateHandler[F] =
    map((update, action) => action.orElse(next.run(update)))

object UpdateHandler extends EventHandlers:
  /** Match a command on a new ordinary message. */
  def command[F[_]: Monad](name: Command, username: Option[Username] = None): CommandRoute[F] =
    onMessage.command[F](name, username)

  /** Match a command using the bot's active usernames. */
  def botCommand[F[_]: Monad](name: Command): CommandRoute[BotF[F]] =
    onMessage.botCommand[F](name)

  /** Match a new ordinary message without a leading command. */
  def noCommand[F[_]: Applicative](run: MessageContent => F[Unit]): UpdateHandler[F] =
    onMessage.noCommand(run)

  /** Match any event covered by the partial function. */
  def on[F[_]: Applicative](run: PartialFunction[UpdateEvent, F[Unit]]): UpdateHandler[F] =
    update => OptionT(update.event.collect(run).sequence)

  /** Accept any update, including empty ones. Place this last in a chain. */
  def default[F[_]: Functor](run: Update => F[Unit]): UpdateHandler[F] =
    update => OptionT.liftF(run(update))

  def empty[F[_]: Applicative]: UpdateHandler[F] = _ => OptionT.none

  /** Try handlers in order without nesting a long chain of calls. */
  def first[F[_]: Monad](handlers: UpdateHandler[F]*): UpdateHandler[F] =
    val choices = handlers.toList
    update => OptionT(choices.collectFirstSomeM(_.run(update).value))

  /** Select a handler in the current effect, preserving its decision. */
  def eval[F[_]: FlatMap](select: F[UpdateHandler[F]]): UpdateHandler[F] =
    update => OptionT(select.flatMap(_.run(update).value))

  given [F[_]: Monad]: Monoid[UpdateHandler[F]] with
    def empty: UpdateHandler[F] = UpdateHandler.empty
    def combine(left: UpdateHandler[F], right: UpdateHandler[F]): UpdateHandler[F] =
      left.orElse(right)
