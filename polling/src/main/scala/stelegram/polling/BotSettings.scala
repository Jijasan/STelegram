package stelegram.polling

import cats.MonadThrow
import cats.data.OptionT
import cats.effect.std.Env
import cats.syntax.all.*
import stelegram.types.{AllowedUpdates, Limit, Timeout, Token}

final case class BotSettings(
  token: Token,
  allowedUpdates: Vector[AllowedUpdates],
  timeout: Timeout = Timeout(30),
  limit: Limit = Limit(100)
):
  override def toString: String =
    s"BotSettings(allowedUpdates=$allowedUpdates, timeout=$timeout, limit=$limit)"

  private[polling] def validate: Either[IllegalArgumentException, Unit] =
    Either.raiseUnless(token.value.trim.nonEmpty)(BotSettings.missingToken) >>
      Either.raiseUnless(timeout.value > 0)(new IllegalArgumentException("Polling timeout must be positive")) >>
      Either.raiseUnless((1 to 100).contains(limit.value))(new IllegalArgumentException("Limit must be 1-100"))

object BotSettings:
  private def missingToken = new IllegalArgumentException("Missing TELEGRAM_BOT_TOKEN")

  def fromEnv[F[_]: {MonadThrow, Env as env}](allowedUpdates: Vector[AllowedUpdates]): F[BotSettings] =
    OptionT(env.get("TELEGRAM_BOT_TOKEN"))
      .map(_.trim)
      .filter(_.nonEmpty)
      .getOrRaise(missingToken)
      .map(token => BotSettings(Token(token), allowedUpdates))
