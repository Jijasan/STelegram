package stelegram.example.lunch

import cats.data.ReaderT
import cats.effect.{IO, IOApp, Ref}
import stelegram.polling.{BotInfo, BotSettings, HandlerBot}
import stelegram.types.AllowedUpdates

object LunchBot extends IOApp.Simple:
  val allowedUpdates = Vector(
    AllowedUpdates("message"), AllowedUpdates("callback_query"),
    AllowedUpdates("poll_answer"), AllowedUpdates("poll")
  )

  def run: IO[Unit] =
    Ref.of[IO, PollReplies.Open](Map.empty).flatMap { open =>
      HandlerBot[IO](
        handler = LunchHandler.routes[IO](open.mapK(ReaderT.liftK[IO, BotInfo])),
        settings = BotSettings.fromEnv[IO](allowedUpdates)
      ).run
    }
