package stelegram.polling

import cats.effect.{Deferred, IO, Ref, Resource}
import cats.syntax.all.*
import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import org.http4s.*
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import scala.concurrent.duration.*
import stelegram.api.{BotApi, SendMessageRequest, SendMessageResponse, TextService}
import stelegram.{bot, types as nt}
import stelegram.example.EchoHandler
import stelegram.types.{AllowedUpdates, ChatId, Limit, Text, Timeout, Token, UpdateId}

class PollingSuite extends CatsEffectSuite:
  private val settings = BotSettings(Token("123:test"), Vector(AllowedUpdates("message")))
  private val chatId = -1001234567890L
  private val message = Json.obj(
    "message_id" -> 9.asJson,
    "date" -> 1700000000.asJson,
    "chat" -> Json.obj("id" -> chatId.asJson, "type" -> "supergroup".asJson),
    "from" -> Json.obj("id" -> 5000000000L.asJson, "is_bot" -> false.asJson, "first_name" -> "Ada".asJson),
    "text" -> "Hi, 世界!".asJson
  )

  private def update(id: Long, body: Json = message): Json =
    Json.obj("update_id" -> id.asJson, "message" -> body)

  private def success(result: Json): Response[IO] =
    Response[IO]().withEntity(Json.obj("ok" -> true.asJson, "result" -> result))

  private def batch(updates: Json*): Response[IO] = success(Json.arr(updates*))
  private val sent = success(message.mapObject(_.add("message_id", 10.asJson)))

  private case class Call(method: Method, uri: Uri, body: Json)
  private case class Run(calls: Vector[Call], error: Option[String], released: Boolean)

  private def poll(offset: Option[Long] = None, config: BotSettings = settings): Call =
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/getUpdates", Json.obj(
      "offset" -> offset.asJson,
      "timeout" -> config.timeout.value.asJson,
      "limit" -> config.limit.value.asJson,
      "allowed_updates" -> config.allowedUpdates.map(_.value).asJson
    ).dropNullValues)

  private def send(extra: (String, Json)*): Call =
    val fields = Seq("chat_id" -> chatId.asJson, "text" -> "Hi, 世界!".asJson) ++ extra
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/sendMessage", Json.fromFields(fields))

  // Hold the final request open so cancellation exercises the actual polling loop.
  private def simulate(
    replies: List[Response[IO]],
    config: BotSettings = settings,
    handler: BotApi[IO] => UpdateHandler[IO] = api => EchoHandler(TextService(api))
  ): IO[Run] =
    for
      calls <- Ref.of[IO, Vector[Call]](Vector.empty)
      pending <- Ref.of[IO, List[Response[IO]]](replies)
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

  test("the echo handler needs only the text service") {
    val incoming = bot.Message(
      message_id = nt.MessageId(7), date = nt.Date(42),
      chat = bot.Chat(ChatId(chatId), nt.Type("private")), text = Some(Text("hello"))
    )
    for
      captured <- Ref.of[IO, Vector[SendMessageRequest]](Vector.empty)
      texts = new TextService[IO]:
        def sendMessage(request: SendMessageRequest): IO[SendMessageResponse] =
          captured.update(_ :+ request).as(SendMessageResponse(incoming))
      _ <- EchoHandler(texts).handle(bot.Update(UpdateId(1), message = Some(incoming)))
      calls <- captured.get
    yield assertEquals(calls, Vector(SendMessageRequest(Text("hello"), chat_id = Some(ChatId(chatId)))))
  }

  test("poll, echo to the original chat and forum topic, then confirm and release on cancellation") {
    val topic = message.mapObject(_.add("message_thread_id", 42.asJson).add("is_topic_message", true.asJson))
    simulate(List(batch(update(7, topic)), sent)).map { run =>
      assertEquals(run, Run(Vector(poll(), send("message_thread_id" -> 42.asJson), poll(Some(8))), None, true))
    }
  }

  test("empty polls keep the current offset and later batches advance it") {
    simulate(List(batch(), batch(update(8)), sent, batch(), batch(update(13)), sent)).map { run =>
      assertEquals(run.calls, Vector(poll(), poll(), send(), poll(Some(9)), poll(Some(9)), send(), poll(Some(14))))
      assertEquals(run.error, None)
    }
  }

  test("custom handler gets ordered updates once and the configured subscription, timeout and limit are used") {
    val config = settings.copy(allowedUpdates = Vector.empty, timeout = Timeout(15), limit = Limit(5))
    val replies = List(batch(update(11), update(5), update(5)), batch(update(11), update(12)))
    for
      seen <- Ref.of[IO, Vector[UpdateId]](Vector.empty)
      run <- simulate(replies, config, _ => update => seen.update(_ :+ update.update_id))
      ids <- seen.get
    yield
      assertEquals(run.calls, Vector(poll(None, config), poll(Some(12), config), poll(Some(13), config)))
      assertEquals(ids, Vector(UpdateId(5), UpdateId(11), UpdateId(12)))
  }

  test("ignore bot, non-text and previously queued unrelated updates while advancing the offset") {
    val bot = message.mapObject(_.add("from", Json.obj(
      "id" -> 5.asJson, "first_name" -> "Bot".asJson, "is_bot" -> true.asJson
    )))
    val photo = message.mapObject(_.remove("text").add("photo", Json.arr()))
    val edited = Json.obj("update_id" -> 12.asJson, "edited_message" -> message)
    simulate(List(batch(update(8, bot), update(9, photo), edited))).map { run =>
      assertEquals(run.calls, Vector(poll(), poll(Some(13))))
    }
  }

  test("preserve direct message topics and omit ordinary reply thread IDs") {
    val topic = message.mapObject(_.add("direct_messages_topic", Json.obj("topic_id" -> 99.asJson)))
    val reply = message.mapObject(_.add("message_thread_id", 5.asJson))
    simulate(List(batch(update(3, topic), update(4, reply)), sent, sent)).map { run =>
      assertEquals(run.calls, Vector(poll(), send("direct_messages_topic_id" -> 99.asJson), send(), poll(Some(5))))
    }
  }

  test("stop before confirming a failed update or handling later updates") {
    val rejected = Response[IO]().withEntity(Json.obj("ok" -> false.asJson, "error_code" -> 403.asJson))
    simulate(List(batch(update(1), update(2), update(3)), sent, rejected)).map { run =>
      assertEquals(run.calls, Vector(poll(), send(), send()))
      assertEquals(run.error, Some("Telegram sendMessage failed (403)"))
      assert(run.released)
    }
  }

  test("a transient polling failure retries at the same offset") {
    val unavailable = Response[IO](Status.ServiceUnavailable).withEntity(Json.obj("ok" -> false.asJson))
    simulate(List(batch(update(1)), sent, unavailable, batch(update(3)), sent)).map { run =>
      assertEquals(run.calls, Vector(poll(), send(), poll(Some(2)), poll(Some(2)), send(), poll(Some(4))))
      assertEquals(run.error, None)
    }
  }

  test("a rate-limited send retries after Telegram's delay before confirming the update") {
    val limited = Response[IO](Status.TooManyRequests).withEntity(Json.obj(
      "ok" -> false.asJson,
      "error_code" -> 429.asJson,
      "parameters" -> Json.obj("retry_after" -> 1.asJson)
    ))
    for
      start <- IO.monotonic
      run <- simulate(List(batch(update(20)), limited, sent))
      end <- IO.monotonic
    yield
      assertEquals(run.calls, Vector(poll(), send(), send(), poll(Some(21))))
      assert(end - start >= 1.second)
      assertEquals(run.error, None)
  }

  test("invalid response or malformed update fails without acknowledgment") {
    List(success(Json.obj()), batch(update(1), update(2, Json.obj()))).traverse_ { response =>
      simulate(List(response)).map { run =>
        assertEquals(run.calls, Vector(poll()))
        assertEquals(run.error, Some("Invalid Telegram getUpdates result"))
      }
    }
  }

  test("unauthorized and conflicting polls fail without modifying Telegram configuration") {
    List(Status.Unauthorized, Status.Conflict).traverse_ { status =>
      simulate(List(Response[IO](status))).map { run =>
        assertEquals(run.calls, Vector(poll()))
        assert(run.error.exists(_.contains(status.code.toString)))
        assert(run.released)
      }
    }
  }

  test("invalid polling settings fail before opening the client") {
    List(
      settings.copy(token = Token("")),
      settings.copy(timeout = Timeout(0)),
      settings.copy(limit = Limit(0)),
      settings.copy(limit = Limit(101))
    ).traverse_ { invalid =>
      simulate(Nil, invalid).map { run =>
        assert(run.error.isDefined)
        assert(run.calls.isEmpty)
        assert(!run.released)
      }
    }
  }

  test("transport errors and settings do not expose credentials or retry ambiguous sends") {
    val client = Client.fromHttpApp(HttpApp[IO](req => IO.raiseError(new RuntimeException(req.uri.renderString))))
    val messages = TextService(BotApi.http(client, settings.token))
    messages.sendMessage(SendMessageRequest(Text("hello"), chat_id = Some(ChatId(5)))).attempt.map { result =>
      assertEquals(result.left.map(_.getMessage), Left("Telegram sendMessage request failed"))
      assert(!settings.toString.contains(settings.token.value))
    }
  }
