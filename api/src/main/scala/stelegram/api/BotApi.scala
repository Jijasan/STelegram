package stelegram.api

import cats.effect.Async
import cats.effect.std.Console
import cats.syntax.all.*
import fs2.Stream
import io.circe.{Decoder, Json, JsonObject}
import org.http4s.{Method, Request, Status}
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import org.http4s.multipart.{Multiparts, Part}
import scala.concurrent.duration.*
import stelegram.bot.InputFile
import stelegram.types.Token

/** Transport shared by independently constructed services. The decoder reads
  * the result field of a successful Telegram response.
  */
trait BotApi[F[_]]:
  def call[A](
    method: String,
    params: JsonObject,
    files: Map[String, InputFile] = Map.empty
  )(decoder: Decoder[A]): F[A]

object BotApi:
  private final class TemporaryFailure(message: String, val retryAfter: Option[FiniteDuration] = None)
    extends RuntimeException(message)

  def http[F[_]: {Async as F, Console as console}](client: Client[F], token: Token): BotApi[F] = new BotApi[F]:
    private val base = uri"https://api.telegram.org" / s"bot${token.value}"

    def call[A](method: String, params: JsonObject, files: Map[String, InputFile])(decoder: Decoder[A]): F[A] =
      val request = Request[F](Method.POST, base / method)
      val prepared =
        if files.isEmpty then F.pure(request.withEntity(Json.fromJsonObject(params)))
        else multipart(request, params, files)

      def attempt(delay: FiniteDuration): F[A] =
        prepared.flatMap { req =>
          client.run(req)
            .use { response =>
              response.attemptAs[Json].value.map(body => (response.status, body.getOrElse(Json.Null)))
            }
            // Transport failures can include the token-bearing URI.
            .adaptError { case _ => new TemporaryFailure(s"Telegram $method request failed") }
            .flatMap { (status, json) => decode(method, status, json, decoder) }
        }.recoverWith {
          // A lost response to a mutation may still mean it succeeded.
          case error: TemporaryFailure if method == "getUpdates" || error.retryAfter.isDefined =>
            val wait = error.retryAfter.getOrElse(delay)
            console.errorln(s"${error.getMessage}. Retrying in $wait") >>
              F.sleep(wait) >> attempt((delay * 2).min(30.seconds))
        }

      attempt(1.second)

    private def multipart(
      request: Request[F],
      params: JsonObject,
      files: Map[String, InputFile]
    ): F[Request[F]] =
      val invalid = files.exists { (key, file) =>
        params.contains(key) || !key.matches("[A-Za-z0-9_-]+") ||
          file.filename.value.exists(c => c.isControl || c == '"')
      }
      if invalid then F.raiseError(new IllegalArgumentException("Invalid attachment name or filename"))
      else
        val fields = params.toVector.map { (key, value) =>
          Part.formData[F](key, value.asString.getOrElse(value.noSpaces))
        }
        val uploads = files.toVector.map { (key, file) =>
          Part.fileData[F](key, file.filename.value, Stream.emits(file.bytes.value).covary[F])
        }
        Multiparts.forSync[F].flatMap(_.multipart(fields ++ uploads)).map { form =>
          request.withEntity(form).withHeaders(form.headers)
        }

    private def decode[A](method: String, status: Status, json: Json, decoder: Decoder[A]): F[A] =
      val cursor = json.hcursor
      if status.isSuccess && cursor.get[Boolean]("ok").contains(true) then
        cursor.get("result")(using decoder)
          .leftMap(_ => new RuntimeException(s"Invalid Telegram $method result"))
          .liftTo[F]
      else
        val code = cursor.get[Int]("error_code").getOrElse(status.code)
        val message = s"Telegram $method failed ($code)"
        if code == 429 then
          val retryAfter = cursor.downField("parameters").get[Int]("retry_after").toOption
            .filter(_ > 0).map(_.seconds)
          F.raiseError(new TemporaryFailure(message, retryAfter))
        else if code >= 500 then F.raiseError(new TemporaryFailure(message))
        else if code == 409 && method == "getUpdates" then
          F.raiseError(new RuntimeException(s"$message. Check for another poller or an active webhook."))
        else if status.isSuccess && code == status.code then
          F.raiseError(new RuntimeException(s"Invalid Telegram $method response"))
        else F.raiseError(new RuntimeException(message))
