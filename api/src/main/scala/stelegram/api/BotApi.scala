package stelegram.api

import cats.~>
import cats.effect.Async
import cats.effect.std.Console
import cats.syntax.all.*
import fs2.Stream
import io.circe.{Decoder, Json, JsonObject}
import io.circe.syntax.*
import org.http4s.{Method, Request, Status}
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import org.http4s.multipart.{Multiparts, Part}
import scala.concurrent.duration.*
import stelegram.bot.InputFile
import stelegram.types.{AttachmentName, Token}

/** The method instance pairs the request with its response and wire codecs. */
trait BotApi[F[_]]:
  def call[Q, A](request: Q)(using BotMethod[Q, A]): F[A]

  final def mapK[G[_]](lift: F ~> G): BotApi[G] = new BotApi[G]:
    def call[Q, A](request: Q)(using BotMethod[Q, A]): G[A] =
      lift(BotApi.this.call[Q, A](request))

object BotApi:
  def apply[F[_]: BotApi as api]: BotApi[F] = api

  private final class TemporaryFailure(message: String, val retryAfter: Option[FiniteDuration] = None)
    extends RuntimeException(message)

  def http[F[_]: {Async as async, Console as console}](client: Client[F], token: Token): BotApi[F] = new BotApi[F]:
    private val base = uri"https://api.telegram.org" / s"bot${token.value}"

    def call[Q, A](input: Q)(using endpoint: BotMethod[Q, A]): F[A] =
      endpoint.validate(input).liftTo[F] *> async.defer(send[Q, A](input))

    private def send[Q, A](input: Q)(using endpoint: BotMethod[Q, A]): F[A] =
      import endpoint.given
      val method = endpoint.name.value
      val request = Request[F](Method.POST, base / method)
      val body = input.asJson.deepDropNullValues
      val files = endpoint.files(input)
      val prepared =
        if files.isEmpty then async.pure(request.withEntity(body))
        else body.asObject
          .liftTo[F](new IllegalArgumentException(s"Expected object parameters for $method"))
          .flatMap(multipart(request, _, files))

      def attempt(delay: FiniteDuration): F[A] =
        prepared.flatMap { req =>
          client.run(req)
            .use { response =>
              response.attemptAs[Json].getOrElse(Json.Null).tupleLeft(response.status)
            }

            // Transport failures can include the token-bearing URI.
            .adaptError { case _ => new TemporaryFailure(s"Telegram $method request failed") }
            .flatMap { (status, json) => decode[A](method, status, json) }
        }.recoverWith {

          // A lost response to a mutation may still mean it succeeded.
          case error: TemporaryFailure if method == "getUpdates" || error.retryAfter.isDefined =>
            val wait = error.retryAfter.getOrElse(delay)
            console.errorln(s"${error.getMessage}. Retrying in $wait") >>
              async.sleep(wait) >> attempt((delay * 2).min(30.seconds))
        }

      attempt(1.second)

    private def multipart(
      request: Request[F],
      params: JsonObject,
      files: Map[AttachmentName, InputFile]
    ): F[Request[F]] =
      val invalid = files.exists { (key, file) =>
        params.contains(key.value) || !key.value.matches("[A-Za-z0-9_-]+") ||
          file.filename.value.exists(c => c.isControl || c == '"')
      }
      if invalid then async.raiseError(new IllegalArgumentException("Invalid attachment name or filename"))
      else
        val fields = params.toVector.map { (key, value) =>
          Part.formData[F](key, value.asString.getOrElse(value.noSpaces))
        }
        val uploads = files.toVector.map { (key, file) =>
          Part.fileData[F](key.value, file.filename.value, Stream.emits(file.bytes.value).covary[F])
        }
        Multiparts.forSync[F].flatMap(_.multipart(fields ++ uploads)).map { form =>
          request.withEntity(form).withHeaders(form.headers)
        }

    private def decode[A: Decoder](method: String, status: Status, json: Json): F[A] =
      val cursor = json.hcursor
      if status.isSuccess && cursor.get[Boolean]("ok").contains(true) then
        json.as[A]
          .leftMap(_ => new RuntimeException(s"Invalid Telegram $method result"))
          .liftTo[F]
      else async.raiseError {
        val code = cursor.get[Int]("error_code").getOrElse(status.code)
        val message = s"Telegram $method failed ($code)"
        if code == 429 then
          val retryAfter = cursor.downField("parameters").get[Int]("retry_after").toOption
            .filter(_ > 0).map(_.seconds)
          new TemporaryFailure(message, retryAfter)
        else if code >= 500 then new TemporaryFailure(message)
        else if code == 409 && method == "getUpdates" then
          new RuntimeException(s"$message. Check for another poller or an active webhook.")
        else if status.isSuccess && code == status.code then
          new RuntimeException(s"Invalid Telegram $method response")
        else new RuntimeException(message)
      }
