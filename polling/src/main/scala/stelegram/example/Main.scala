package stelegram.example

import cats.effect.{IO, IOApp}
import stelegram.polling.{BotSettings, HandlerBot}
import stelegram.types.AllowedUpdates

object Main extends HandlerBot[IO](
  handler = EchoHandler.routes[IO],
  settings = BotSettings.fromEnv[IO](Vector(AllowedUpdates("message"), AllowedUpdates("business_message")))
) with IOApp.Simple
