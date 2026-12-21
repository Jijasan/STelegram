package stelegram.api

import cats.effect.{IO, Ref}
import cats.syntax.all.*
import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import org.http4s.*
import org.http4s.circe.*
import org.http4s.client.Client
import org.http4s.implicits.*
import stelegram.{bot, types as nt}

class ServicesSuite extends CatsEffectSuite:
  private val chat = Json.obj("id" -> 5000000000L.asJson, "type" -> "private".asJson)
  private val message = Json.obj("message_id" -> 19.asJson, "chat" -> chat, "date" -> 321.asJson)
  private val upload = bot.InputFile(nt.FileName("pic.jpg"), nt.Bytes("photo bytes".getBytes("UTF-8").toVector))

  private def stub(result: Json)(record: Request[IO] => IO[Unit]): BotApi[IO] =
    val client = Client.fromHttpApp(HttpApp[IO] { request =>
      record(request).as(Response[IO]().withEntity(Json.obj("ok" -> true.asJson, "result" -> result)))
    })
    BotApi.http(client, nt.Token("123:test"))

  private def jsonCall[A](method: String, params: Json, result: Json)(send: BotApi[IO] => IO[A]): IO[A] =
    for
      log <- Ref.of[IO, Vector[(Method, Uri, Json)]](Vector.empty)
      api = stub(result)(r => r.as[Json].flatMap(body => log.update(_ :+ (r.method, r.uri, body))))
      response <- send(api)
      requests <- log.get
    yield
      assertEquals(requests, Vector((Method.POST, uri"https://api.telegram.org/bot123:test" / method, params)))
      response

  test("text service encodes optional fields and returns a full message with nested content") {
    val request = SendMessageRequest(
      text = nt.Text("hello"),
      chat_id = Some(nt.ChatIdString("@destination")),
      disable_notification = Some(false),
      reply_markup = Some(bot.InlineKeyboardMarkup(Vector(Vector(
        bot.InlineKeyboardButton(nt.Text("go"), callback_data = Some(nt.CallbackData("go")))
      ))))
    )
    val button = Json.obj("text" -> "go".asJson, "callback_data" -> "go".asJson)
    val params = Json.obj(
      "text" -> "hello".asJson, "chat_id" -> "@destination".asJson, "disable_notification" -> false.asJson,
      "reply_markup" -> Json.obj("inline_keyboard" -> Json.arr(Json.arr(button)))
    )
    val result = message.deepMerge(Json.obj(
      "text" -> "hello".asJson, "reply_to_message" -> message,
      "entities" -> Json.arr(Json.obj("type" -> "bold".asJson, "offset" -> 0.asJson, "length" -> 5.asJson))
    ))
    jsonCall("sendMessage", params, result)(api => TextService(api).sendMessage(request)).map { response =>
      assertEquals(response.result.chat.id.value, 5000000000L)
      assertEquals(response.result.reply_to_message.map(_.message_id.value), Some(19L))
      assertEquals(response.result.entities.toVector.flatten.map(_.`type`.value), Vector("bold"))
    }
  }

  test("commands encode discriminator tags, arrays and numeric chat IDs") {
    val request = SetMyCommandsRequest(
      Vector(bot.BotCommand(nt.Command("help"), nt.Description("Help"))),
      Some(bot.BotCommandScopeChat(chat_id = nt.ChatId(-55)))
    )
    val params = Json.obj(
      "commands" -> Json.arr(Json.obj("command" -> "help".asJson, "description" -> "Help".asJson)),
      "scope" -> Json.obj("type" -> "chat".asJson, "chat_id" -> (-55).asJson)
    )
    jsonCall("setMyCommands", params, Json.True)(api => CommandsService(api).setMyCommands(request))
      .map(response => assertEquals(response, SetMyCommandsResponse(true)))
  }

  test("members service selects the variant by status and rejects unknown tags") {
    val request = GetChatMemberRequest(nt.ChatId(5), nt.UserId(6))
    val params = Json.obj("chat_id" -> 5.asJson, "user_id" -> 6.asJson)
    def member(status: String) = Json.obj(
      "status" -> status.asJson,
      "user" -> Json.obj("id" -> 6.asJson, "is_bot" -> false.asJson, "first_name" -> "Ada".asJson)
    )
    for
      response <- jsonCall("getChatMember", params, member("left"))(api => MembersService(api).getChatMember(request))
      unknown <- MembersService(stub(member("invalid"))(_ => IO.unit)).getChatMember(request).attempt
    yield
      assertEquals(response.result, bot.ChatMemberLeft(user = bot.User(nt.UserId(6), nt.IsBot(false), nt.FirstName("Ada"))): bot.ChatMember)
      assert(unknown.isLeft)
  }

  test("empty requests encode as objects and list results preserve element types") {
    val commands = Json.arr(Json.obj("command" -> "help".asJson, "description" -> "Help".asJson))
    jsonCall("getMyCommands", Json.obj(), commands)(api => CommandsService(api).getMyCommands(GetMyCommandsRequest()))
      .map(response => assertEquals(response.result.map(_.command.value), Vector("help")))
  }

  test("getMe validates the fixed bot tag and returns BotFullInfo") {
    val flags = Vector(
      "can_join_groups", "can_read_all_group_messages", "supports_guest_queries", "supports_inline_queries",
      "needs_inline_query_location", "can_connect_to_business", "has_main_web_app", "has_topics_enabled",
      "allows_users_to_create_topics", "has_topic_sidebar", "can_manage_bots", "supports_join_request_queries"
    )
    val info = Json.fromFields(flags.map(_ -> Json.False)).deepMerge(Json.obj(
      "id" -> 5000000000L.asJson, "is_bot" -> true.asJson, "first_name" -> "Echo".asJson
    ))
    for
      me <- jsonCall("getMe", Json.obj(), info)(api => SessionService(api).getMe(GetMeRequest()))
      invalid = info.mapObject(_.add("is_bot", Json.False))
      rejected <- SessionService(stub(invalid)(_ => IO.unit)).getMe(GetMeRequest()).attempt
    yield
      assertEquals(me.result.id.value, 5000000000L)
      assertEquals(me.result.first_name.value, "Echo")
      assert(rejected.isLeft)
  }

  test("managed bot tokens are typed and redacted in response diagnostics") {
    val request = GetManagedBotTokenRequest(nt.UserId(7))
    val result = "secret-token"
    jsonCall("getManagedBotToken", Json.obj("user_id" -> 7.asJson), result.asJson) { api =>
      ManagedBotsService(api).getManagedBotToken(request)
    }.map { response =>
      assertEquals(response.result.value, result)
      assert(!response.toString.contains(result))
    }
  }

  test("file references stay in JSON") {
    val params = Json.obj("chat_id" -> 3.asJson, "photo" -> "existing-file".asJson)
    jsonCall("sendPhoto", params, message) { api =>
      MediaService(api).sendPhoto(SendPhotoRequest("existing-file", chat_id = Some(nt.ChatId(3))))
    }.map(response => assertEquals(response.result.message_id.value, 19L))
  }

  private def multipart[A](result: Json)(send: BotApi[IO] => IO[A]): IO[String] =
    for
      log <- Ref.of[IO, String]("")
      api = stub(result)(req => req.bodyText.compile.string.flatMap(s => log.set(req.headers.toString + s)))
      _ <- send(api)
      wire <- log.get
    yield
      assert(wire.contains("multipart/form-data"))
      assert(wire.contains("boundary="))
      assert(wire.contains("pic.jpg"))
      assert(wire.contains("photo bytes"))
      wire

  test("direct uploads carry binary file parts and scalar form fields") {
    multipart(message) { api =>
      MediaService(api).sendPhoto(SendPhotoRequest(upload, chat_id = Some(nt.ChatId(42))))
    }.map { wire =>
      assert(wire.contains("name=\"photo\""))
      assert(wire.contains("name=\"chat_id\""))
      assert(wire.contains("42"))
    }
  }

  test("albums encode nested media as JSON and attach named files") {
    val album = SendMediaGroupRequest(
      nt.ChatId(3),
      Vector(bot.InputMediaPhoto(media = nt.Media("attach://first")), bot.InputMediaPhoto(media = nt.Media("file-id"))),
      attachments = Map("first" -> upload)
    )
    multipart(Json.arr(message, message))(api => MediaService(api).sendMediaGroup(album)).map { wire =>
      assert(wire.contains("name=\"first\""))
      assert(wire.contains("attach://first"))
      assert(wire.contains("\"type\":\"photo\""))
    }
  }

  test("polling decodes a non-message update without an echo-specific decoder") {
    val result = Json.arr(Json.obj("update_id" -> 2.asJson, "edited_message" -> message))
    jsonCall("getUpdates", Json.obj(), result)(api => UpdatesService(api).getUpdates(GetUpdatesRequest()))
      .map(r => assertEquals(r.result.flatMap(_.edited_message.map(_.message_id.value)), Vector(19L)))
  }
