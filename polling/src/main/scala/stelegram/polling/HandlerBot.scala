package stelegram.polling

import cats.effect.{Async, Resource}
import cats.effect.std.Console
import cats.syntax.all.*
import fs2.io.net.Network
import org.http4s.ember.client.EmberClientBuilder
import scala.concurrent.duration.*
import stelegram.api.{BotApi, GetUpdatesRequest, UpdatesService}
import stelegram.bot.Update
import stelegram.types.Offset

trait UpdateHandler[F[_]]:
  def handle(update: Update): F[Unit]

class HandlerBot[F[_]: {Async, Network, Console as console}](
  handler: BotApi[F] => UpdateHandler[F],
  settings: F[BotSettings]
):
  final def run: F[Unit] = runWith { config =>
    val deadline = config.timeout.value.seconds + 10.seconds
    EmberClientBuilder.default[F]
      .withTimeout(deadline)
      .withIdleConnectionTime(deadline)
      .build
      .map(BotApi.http(_, config.token))
  }

  def runWith(connect: BotSettings => Resource[F, BotApi[F]]): F[Unit] =
    for
      config <- settings
      _ <- config.validate.liftTo[F]
      _ <- connect(config).use(api => poll(config, UpdatesService(api), handler(api)))
    yield ()

  private def poll(config: BotSettings, updates: UpdatesService[F], process: UpdateHandler[F]): F[Unit] =
    val request = GetUpdatesRequest(
      timeout = Some(config.timeout),
      limit = Some(config.limit),
      allowed_updates = Some(config.allowedUpdates)
    )

    def handle(next: Option[Offset], update: Update): F[Option[Offset]] =
      val id = update.update_id.value
      if next.exists(_.value > id) then next.pure[F]
      else
        process.handle(update)
          .onError { case _ => console.errorln(s"Handler failed for update $id") }
          .as(Option(Offset(id + 1)))

    // The next request confirms every update below its offset.
    def loop(offset: Option[Offset]): F[Unit] =
      updates.getUpdates(request.copy(offset = offset))
        .flatMap(_.result.sortBy(_.update_id.value).foldLeftM(offset)(handle))
        .flatMap(loop)

    loop(None)
