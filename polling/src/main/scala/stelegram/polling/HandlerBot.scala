package stelegram.polling

import cats.data.ReaderT
import cats.effect.{Async, Resource}
import cats.effect.std.Console
import cats.syntax.all.*
import fs2.io.net.Network
import io.scalaland.chimney.dsl.*
import org.http4s.ember.client.EmberClientBuilder
import scala.concurrent.duration.*
import stelegram.api.BotApi
import stelegram.api.platform.lifecycle.session.SessionService
import stelegram.api.platform.lifecycle.session.domain.requests.GetMeRequest
import stelegram.api.platform.lifecycle.updates.UpdatesService
import stelegram.api.platform.lifecycle.updates.domain.requests.GetUpdatesRequest
import stelegram.bot.Update
import stelegram.types.Offset

class HandlerBot[F[_]: {Async, Network, Console as console}](
  handler: BotApi[BotF[F]] ?=> UpdateHandler[BotF[F]],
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
    settings.flatTap(_.validate.liftTo[F]).flatMap { config =>
      connect(config).use { api =>
        given BotApi[F] = api
        SessionService[F].getMe(GetMeRequest()).flatMap { me =>
          given BotApi[BotF[F]] = api.mapK(ReaderT.liftK[F, BotInfo])
          poll(config, handler).run(me.result)
        }
      }
    }

  private def poll(config: BotSettings, process: UpdateHandler[BotF[F]])(using
    UpdatesService[BotF[F]]
  ): BotF[F][Unit] =
    def handle(next: Option[Offset], update: Update): BotF[F][Option[Offset]] =
      val id = update.update_id.value
      if next.exists(_.value > id) then next.pure[BotF[F]]
      else
        process.handle(update)
          .onError { case _ => ReaderT.liftF(console.errorln(s"Handler failed for update $id")) }
          .as(Offset(id + 1).some)

    // The next request confirms every update below its offset.
    none[Offset].iterateForeverM[BotF[F], Unit] { offset =>
      val request = config.into[GetUpdatesRequest]
        .withFieldRenamed(_.allowedUpdates, _.allowed_updates)
        .withFieldConst(_.offset, offset)
        .transform
      UpdatesService[BotF[F]].getUpdates(request)
        .flatMap(_.result.sortBy(_.update_id.value).foldLeftM(offset)(handle))
    }
