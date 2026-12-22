package stelegram.polling

import cats.data.ReaderT
import cats.effect.{Deferred, IO, Ref, Resource}
import cats.effect.std.Env
import cats.mtl.Ask
import cats.syntax.all.*
import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import org.http4s.*
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import scala.concurrent.duration.*
import stelegram.api.BotApi
import stelegram.api.text.TextService
import stelegram.api.text.domain.requests.SendMessageRequest
import stelegram.api.text.domain.responses.SendMessageResponse
import stelegram.{bot, types as nt}
import stelegram.example.EchoHandler
import stelegram.polling.syntax.*
import stelegram.types.{AllowedUpdates, ChatId, Limit, Text, Timeout, Token, UpdateId}

class PollingSuite extends CatsEffectSuite:
  private val settings = BotSettings(Token("123:test"), Vector(AllowedUpdates("message")))
  private val chatId = -1001234567890L
  private val sender = Json.obj("id" -> 5000000000L.asJson, "is_bot" -> false.asJson, "first_name" -> "Ada".asJson)
  private val message = Json.obj(
    "message_id" -> 9.asJson,
    "date" -> 1700000000.asJson,
    "chat" -> Json.obj("id" -> chatId.asJson, "type" -> "supergroup".asJson),
    "from" -> sender,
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

  private val getMe = Call(Method.POST, uri"https://api.telegram.org/bot123:test/getMe", Json.obj())
  private val profile =
    val flags = Vector(
      "can_join_groups", "can_read_all_group_messages", "supports_guest_queries", "supports_inline_queries",
      "needs_inline_query_location", "can_connect_to_business", "has_main_web_app", "has_topics_enabled",
      "allows_users_to_create_topics", "has_topic_sidebar", "can_manage_bots", "supports_join_request_queries"
    )
    Json.fromFields(flags.map(_ -> Json.False)).deepMerge(Json.obj(
      "id" -> 5.asJson, "is_bot" -> true.asJson, "first_name" -> "Echo".asJson,
      "username" -> "echo_bot".asJson, "active_usernames" -> Vector("echo_alt").asJson
    ))
  private val identityResponse = success(profile)

  private def poll(offset: Option[Long] = None, config: BotSettings = settings): Call =
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/getUpdates", Json.obj(
      "offset" -> offset.asJson,
      "timeout" -> config.timeout.value.asJson,
      "limit" -> config.limit.value.asJson,
      "allowed_updates" -> config.allowedUpdates.map(_.value).asJson
    ).dropNullValues)

  private def send(extra: (String, Json)*): Call =
    val fields = Seq(
      "chat_id" -> chatId.asJson,
      "text" -> "Hi, 世界!".asJson,
      "reply_parameters" -> Json.obj("message_id" -> 9.asJson)
    ) ++ extra
    Call(Method.POST, uri"https://api.telegram.org/bot123:test/sendMessage", Json.fromFields(fields))

  // Hold the final request open so cancellation exercises the actual polling loop.
  private def simulate(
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

  test("the echo handler needs only the text service") {
    val incoming = bot.MessageContent(
      message_id = nt.MessageId(7), date = nt.Date(42),
      chat = bot.Chat(ChatId(chatId), nt.Type("private")), content = bot.MessageContent.Text(Text("hello"))
    )
    for
      captured <- Ref.of[IO, Vector[SendMessageRequest]](Vector.empty)
      texts = new TextService[IO]:
        def sendMessage(request: SendMessageRequest): IO[SendMessageResponse] =
          captured.update(_ :+ request).as(SendMessageResponse(incoming))
      update = bot.Update(UpdateId(1), Some(bot.UpdateEvent.MessageReceived(incoming)))
      _ <- EchoHandler[IO](using summon, texts).handle(update)
      calls <- captured.get
    yield assertEquals(calls, Vector(SendMessageRequest(
      Text("hello"), chat_id = Some(ChatId(chatId)),
      reply_parameters = Some(bot.ReplyParameters(message_id = Some(incoming.message_id)))
    )))
  }

  test("poll, echo to the original chat and forum topic, then confirm and release on cancellation") {
    val topic = message.mapObject(_.add("message_thread_id", 42.asJson).add("is_topic_message", true.asJson))
    simulate(List(batch(update(7, topic)), sent)).map { run =>
      assertEquals(run, Run(Vector(getMe, poll(), send("message_thread_id" -> 42.asJson), poll(Some(8))), None, true))
    }
  }

  test("/echo handles text and photo captions, retaining formatting and the original reply target") {
    val prefix = "/echo@echo_alt  "
    val command = Json.obj("type" -> "bot_command".asJson, "offset" -> 0.asJson, "length" -> 14.asJson)
    def bold(offset: Int) = Json.obj("type" -> "bold".asJson, "offset" -> offset.asJson, "length" -> 2.asJson)
    val body = (prefix + "Hi, 世界!").asJson
    val spans = Json.arr(command, bold(prefix.length))
    val request = message.deepMerge(Json.obj("text" -> body, "entities" -> spans))
    val image = message.mapObject(_.remove("text")).deepMerge(Json.obj(
      "photo" -> Json.arr(Json.obj(
        "file_id" -> "p".asJson, "file_unique_id" -> "u".asJson, "width" -> 32.asJson, "height" -> 32.asJson
      )),
      "caption" -> body, "caption_entities" -> spans, "show_caption_above_media" -> Json.True
    ))
    val reply = send("entities" -> Json.arr(bold(0)))
    simulate(List(batch(update(1, request), update(2, image)), sent, sent)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), reply, reply, poll(Some(3))))
    }
  }

  test("echo shares ordinary and business message routing and declines unknown commands") {
    val connection = "business_connection_id" -> "b".asJson
    val business = Json.obj("update_id" -> 2.asJson, "business_message" -> message.deepMerge(Json.obj(connection)))
    val command = message.deepMerge(Json.obj("text" -> "/unknown".asJson, "entities" -> Json.arr(Json.obj(
      "type" -> "bot_command".asJson, "offset" -> 0.asJson, "length" -> 8.asJson
    ))))
    val config = settings.copy(allowedUpdates = Vector(AllowedUpdates("message"), AllowedUpdates("business_message")))
    simulate(List(batch(update(1), business, update(3, command)), sent, sent), config).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(None, config), send(), send(connection), poll(Some(4), config)))
    }
  }

  test("route a mixed batch by top-level event and advance past an unknown event") {
    val edit = Json.obj("update_id" -> 2.asJson, "edited_message" -> message)
    val callback = Json.obj("update_id" -> 3.asJson, "callback_query" -> Json.obj(
      "id" -> "q".asJson, "chat_instance" -> "c".asJson, "data" -> "open".asJson,
      "message" -> message, "from" -> sender
    ))
    val unknown = Json.obj("update_id" -> 4.asJson, "future_event" -> Json.obj())
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      handler = UpdateHandler.on[BotF[IO]] {
        case bot.UpdateEvent.MessageReceived(m) => ReaderT.liftF(calls.update(_ :+ s"new ${m.message_id.value}"))
        case bot.UpdateEvent.MessageEdited(m) => ReaderT.liftF(calls.update(_ :+ s"edit ${m.message_id.value}"))
        case bot.UpdateEvent.CallbackQuery(q) => ReaderT.liftF(calls.update(_ :+ s"callback ${q.id.value}"))
      }
      run <- simulate(List(batch(update(1), edit, callback, unknown)), handler = handler)
      actual <- calls.get
    yield
      assertEquals(actual, Vector("new 9", "edit 9", "callback q"))
      assertEquals(run.calls, Vector(getMe, poll(), poll(Some(5))))
  }

  test("getMe failure releases the client without polling") {
    simulate(Nil, identity = Response[IO](Status.Unauthorized)).map { run =>
      assertEquals(run, Run(Vector(getMe), Some("Telegram getMe failed (401)"), true))
    }
  }

  test("bot commands accept alternate names and let the next handler try foreign commands") {
    def addressed(name: String): Json =
      val text = s"/start@$name"
      message.deepMerge(Json.obj("text" -> s"$text hello".asJson, "entities" -> Json.arr(Json.obj(
        "type" -> "bot_command".asJson, "offset" -> 0.asJson, "length" -> text.length.asJson
      ))))
    for
      seen <- Ref.of[IO, Vector[(BotInfo, Option[Text])]](Vector.empty)
      declined <- Ref.of[IO, Vector[UpdateId]](Vector.empty)
      handler = UpdateHandler.botCommand[IO](nt.Command("start")) { (_, args) =>
        Ask.ask[BotF[IO], BotInfo].flatMap(info => ReaderT.liftF(seen.update(_ :+ (info, args.text))))
      }
      fallback = UpdateHandler.default[BotF[IO]](u => ReaderT.liftF(declined.update(_ :+ u.update_id)))
      run <- simulate(List(batch(update(1, addressed("ECHO_bot")), update(2, addressed("other"))),
        batch(update(3, addressed("echo_alt")))), handler = handler.orElse(fallback))
      (infos, arguments) <- seen.get.map(_.unzip)
      unmatched <- declined.get
    yield
      assertEquals(run.calls, Vector(getMe, poll(), poll(Some(3)), poll(Some(4))))
      assertEquals(infos.map(_.first_name.value), Vector("Echo", "Echo"))
      assertEquals(arguments, Vector.fill(2)(Some(Text("hello"))))
      assertEquals(unmatched, Vector(UpdateId(2)))
      assert(infos.head eq infos.last)
  }

  test("ignoreSelf distinguishes this bot from another bot") {
    val other = message.mapObject(_.add("from", Json.obj(
      "id" -> 6.asJson, "first_name" -> "Other".asJson, "is_bot" -> true.asJson
    )))
    simulate(List(batch(update(10, other)), sent)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), send(), poll(Some(11))))
    }
  }

  test("ignoreSelf respects an Ask instance supplied directly to IO") {
    val self = message.deepMerge(Json.obj("from" -> profile))
    profile.as[BotInfo].liftTo[IO].flatMap { info =>
      given Ask[IO, BotInfo] = Ask.const(info)
      for
        own <- update(1, self).as[bot.Update].liftTo[IO]
        other <- update(2).as[bot.Update].liftTo[IO]
        seen <- Ref.of[IO, Vector[UpdateId]](Vector.empty)
        record = UpdateHandler.default[IO](incoming => seen.update(_ :+ incoming.update_id))
        _ <- List(own, other).traverse_(record.ignoreSelf.handle)
        ids <- seen.get
      yield assertEquals(ids, Vector(UpdateId(2)))
    }
  }

  test("empty polls keep the current offset and later batches advance it") {
    simulate(List(batch(), batch(update(8)), sent, batch(), batch(update(13)), sent)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), poll(), send(), poll(Some(9)), poll(Some(9)), send(), poll(Some(14))))
      assertEquals(run.error, None)
    }
  }

  test("custom handler gets ordered updates once and the configured subscription, timeout and limit are used") {
    val config = settings.copy(allowedUpdates = Vector.empty, timeout = Timeout(15), limit = Limit(5))
    val replies = List(batch(update(11), update(5), update(5)), batch(update(11), update(12)))
    for
      seen <- Ref.of[IO, Vector[UpdateId]](Vector.empty)
      record = UpdateHandler.default[BotF[IO]](update => ReaderT.liftF(seen.update(_ :+ update.update_id)))
      run <- simulate(replies, config, record)
      ids <- seen.get
    yield
      assertEquals(run.calls, Vector(getMe, poll(None, config), poll(Some(12), config), poll(Some(13), config)))
      assertEquals(ids, Vector(UpdateId(5), UpdateId(11), UpdateId(12)))
  }

  test("ignore bot, non-text and previously queued unrelated updates while advancing the offset") {
    val bot = message.mapObject(_.add("from", Json.obj(
      "id" -> 5.asJson, "first_name" -> "Bot".asJson, "is_bot" -> true.asJson
    )))
    val photo = message.mapObject(_.remove("text").add("photo", Json.arr()))
    val edited = Json.obj("update_id" -> 12.asJson, "edited_message" -> message)
    simulate(List(batch(update(8, bot), update(9, photo), edited))).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), poll(Some(13))))
    }
  }

  test("preserve direct message topics and omit ordinary reply thread IDs") {
    val topic = message.mapObject(_.add("direct_messages_topic", Json.obj("topic_id" -> 99.asJson)))
    val reply = message.mapObject(_.add("message_thread_id", 5.asJson))
    simulate(List(batch(update(3, topic), update(4, reply)), sent, sent)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), send("direct_messages_topic_id" -> 99.asJson), send(), poll(Some(5))))
    }
  }

  test("stop before confirming a failed update or handling later updates") {
    val rejected = Response[IO]().withEntity(Json.obj("ok" -> false.asJson, "error_code" -> 403.asJson))
    simulate(List(batch(update(1), update(2), update(3)), sent, rejected)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), send(), send()))
      assertEquals(run.error, Some("Telegram sendMessage failed (403)"))
      assert(run.released)
    }
  }

  test("a transient polling failure retries at the same offset") {
    val unavailable = Response[IO](Status.ServiceUnavailable).withEntity(Json.obj("ok" -> false.asJson))
    simulate(List(batch(update(1)), sent, unavailable, batch(update(3)), sent)).map { run =>
      assertEquals(run.calls, Vector(getMe, poll(), send(), poll(Some(2)), poll(Some(2)), send(), poll(Some(4))))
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
      assertEquals(run.calls, Vector(getMe, poll(), send(), send(), poll(Some(21))))
      assert(end - start >= 1.second)
      assertEquals(run.error, None)
  }

  test("invalid response or malformed update fails without acknowledgment") {
    List(success(Json.obj()), batch(update(1), update(2, Json.obj()))).traverse_ { response =>
      simulate(List(response)).map { run =>
        assertEquals(run.calls, Vector(getMe, poll()))
        assertEquals(run.error, Some("Invalid Telegram getUpdates result"))
      }
    }
  }

  test("unauthorized and conflicting polls fail without modifying Telegram configuration") {
    List(Status.Unauthorized, Status.Conflict).traverse_ { status =>
      simulate(List(Response[IO](status))).map { run =>
        assertEquals(run.calls, Vector(getMe, poll()))
        assert(run.error.exists(_.contains(status.code.toString)))
        assert(run.released)
      }
    }
  }

  test("settings trim the environment token and reject missing or blank values") {
    def load(values: Map[String, String]): IO[BotSettings] =
      given Env[IO] with
        def get(name: String): IO[Option[String]] = IO.pure(values.get(name))
        def entries: IO[Map[String, String]] = IO.pure(values)
      BotSettings.fromEnv[IO](settings.allowedUpdates)

    val key = "TELEGRAM_BOT_TOKEN"
    for
      valid <- load(Map(key -> "  123:test  "))
      _ <- List(Map.empty[String, String], Map(key -> "   ")).traverse_ { values =>
        load(values).interceptMessage[IllegalArgumentException]("Missing TELEGRAM_BOT_TOKEN")
      }
    yield assertEquals(valid, settings)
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
