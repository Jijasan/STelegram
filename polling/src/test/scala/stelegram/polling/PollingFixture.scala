package stelegram.polling

import cats.effect.*
import cats.syntax.all.*
import io.circe.Json
import io.circe.syntax.*
import org.http4s.*
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import scala.concurrent.duration.*
import stelegram.api.BotApi
import stelegram.example.EchoHandler
import stelegram.types as nt

private[polling] object PollingFixture:
  val settings = BotSettings(nt.Token("123:test"), Vector(nt.AllowedUpdates("message")))
  val chatId = -1001234567890L
  val sender = Json.obj("id" -> 5000000000L.asJson, "is_bot" -> false.asJson, "first_name" -> "Ada".asJson)
  val message = Json.obj(
    "message_id" -> 9.asJson,
    "date" -> 1700000000.asJson,
    "chat" -> Json.obj("id" -> chatId.asJson, "type" -> "supergroup".asJson),
    "from" -> sender,
    "text" -> "Hi, 世界!".asJson
  )

  def update(id: Long, body: Json = message): Json =
    Json.obj("update_id" -> id.asJson, "message" -> body)

  def success(result: Json): Response[IO] =
    Response[IO]().withEntity(Json.obj("ok" -> true.asJson, "result" -> result))

  def batch(updates: Json*): Response[IO] = success(Json.arr(updates*))
  val sent = success(message.mapObject(_.add("message_id", 10.asJson)))

  case class Call(method: Method, uri: Uri, body: Json)
  case class Run(calls: Vector[Call], error: Option[String], released: Boolean)

  val getMe = Call(Method.POST, uri"https://api.telegram.org/bot123:test/getMe", Json.obj())
  val profile =
    val flags = Vector(
      "can_join_groups", "can_read_all_group_messages", "supports_guest_queries", "supports_inline_queries",
      "needs_inline_query_location", "can_connect_to_business", "has_main_web_app", "has_topics_enabled",
      "allows_users_to_create_topics", "has_topic_sidebar", "can_manage_bots", "supports_join_request_queries"
    )
    Json.fromFields(flags.map(_ -> Json.False)).deepMerge(Json.obj(
      "id" -> 5.asJson, "is_bot" -> true.asJson, "first_name" -> "Echo".asJson,
      "username" -> "echo_bot".asJson, "active_usernames" -> Vector("echo_alt").asJson
    ))
  val identityResponse = success(profile)

  def poll(offset: Option[Long] = None, config: BotSettings = settings): Call =
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/getUpdates", Json.obj(
      "offset" -> offset.asJson,
      "timeout" -> config.timeout.value.asJson,
      "limit" -> config.limit.value.asJson,
      "allowed_updates" -> config.allowedUpdates.map(_.value).asJson
    ).dropNullValues)

  def send(extra: (String, Json)*): Call =
    val fields = Seq(
      "chat_id" -> chatId.asJson,
      "text" -> "Hi, 世界!".asJson,
      "reply_parameters" -> Json.obj("message_id" -> 9.asJson)
    ) ++ extra
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/sendMessage", Json.fromFields(fields))

  // Hold the final request open so cancellation exercises the actual polling loop.
  def simulate(
    replies: List[Response[IO]],
    config: BotSettings = settings,
    handler: BotApi[BotF[IO]] ?=> UpdateHandler[BotF[IO]] = EchoHandler.routes[IO],
    identity: Response[IO] = identityResponse
  ): IO[Run] =
    for
      calls <- Ref.of[IO, Vector[Call]](Vector.empty)
      pending <- Ref.of[IO, List[Response[IO]]](identity :: replies)
      waiting <- Deferred[IO, Unit]
      released <- Ref.of[IO, Boolean](false)
      client = Client.fromHttpApp(HttpApp[IO] { request =>
        request.as[Json].flatMap { body =>
          calls.update(_ :+ Call(request.method, request.uri, body))
        } >> pending.modify {
          case head :: tail => tail -> IO.pure(head)
          case Nil => Nil -> (waiting.complete(()) *> IO.never[Response[IO]])
        }.flatten
      })
      bot = HandlerBot[IO](handler, IO.pure(config))
      run = bot.runWith { loaded =>
        Resource.make(IO.pure(BotApi.http(client, loaded.token)))(_ => released.set(true))
      }
      result <- IO.race(run, waiting.get).attempt.timeout(10.seconds)
      actual <- calls.get
      closed <- released.get
    yield Run(actual, result.left.toOption.map(_.getMessage), closed)
