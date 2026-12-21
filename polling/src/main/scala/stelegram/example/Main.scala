package stelegram.example

import cats.effect.{IO, IOApp}
import stelegram.api.TextService
import stelegram.polling.{BotSettings, HandlerBot}
import stelegram.types.AllowedUpdates

object Main extends HandlerBot[IO](
  handler = api => EchoHandler(TextService(api)),
  settings = BotSettings.fromEnv[IO](Vector(AllowedUpdates("message")))
) with IOApp.Simple
