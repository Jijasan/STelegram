package stelegram.polling

import cats.MonadThrow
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
    for
      _ <- Either.cond(token.value.trim.nonEmpty, (), new IllegalArgumentException("Missing TELEGRAM_BOT_TOKEN"))
      _ <- Either.cond(timeout.value > 0, (), new IllegalArgumentException("Polling timeout must be positive"))
      _ <- Either.cond((1 to 100).contains(limit.value), (), new IllegalArgumentException("Limit must be 1-100"))
    yield ()

object BotSettings:
  def fromEnv[F[_]: {MonadThrow, Env as env}](allowedUpdates: Vector[AllowedUpdates]): F[BotSettings] =
    env.get("TELEGRAM_BOT_TOKEN").flatMap { value =>
      value.map(_.trim).filter(_.nonEmpty)
        .liftTo[F](new IllegalArgumentException("Missing TELEGRAM_BOT_TOKEN"))
        .map(token => BotSettings(Token(token), allowedUpdates))
    }
