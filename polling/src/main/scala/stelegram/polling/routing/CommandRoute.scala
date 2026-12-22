package stelegram.polling.routing

import cats.Monad
import cats.data.OptionT
import cats.syntax.all.*
import stelegram.bot.{MessageContent, Update}
import stelegram.polling.UpdateHandler
import stelegram.types.{Command, Username}

/** Bind a callback to a command selected by [[EventSelector.command]] or [[EventSelector.botCommand]]. */
final class CommandRoute[F[_]: Monad] private[routing] (
  select: Update => Option[MessageContent],
  name: Command,
  accepts: Username => F[Boolean]
):

  /** Receive the original message, whether or not the command has arguments. */
  def apply(run: MessageContent => F[Unit]): UpdateHandler[F] =
    handle(cmd => run(cmd.original))

  /** Receive the source and its content without the leading command and separator.
    * A bare text command yields MessageContent.Empty. A bare caption command leaves
    * the attachment intact and removes its caption.
    */
  def apply(run: (MessageContent, MessageContent.Data) => F[Unit]): UpdateHandler[F] =
    handle(cmd => run(cmd.original, cmd.arguments.value))

  private def handle(run: CommandInvocation => F[Unit]): UpdateHandler[F] = update =>
    val matched = select(update).flatMap(CommandInvocation.parse).filter(_.name == name)
    OptionT.fromOption[F](matched)
      .filterF(cmd => cmd.target.fold(true.pure[F])(accepts))
      .semiflatMap(run)
