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
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.api.commands.CommandsService
import stelegram.api.commands.domain.requests.{GetMyCommandsRequest, SetMyCommandsRequest}
import stelegram.api.commands.domain.responses.SetMyCommandsResponse
import stelegram.api.invites.domain.requests.CreateChatSubscriptionInviteLinkRequest
import stelegram.api.managedbots.ManagedBotsService
import stelegram.api.managedbots.domain.requests.GetManagedBotTokenRequest
import stelegram.api.media.MediaService
import stelegram.api.media.domain.requests.{SendMediaGroupRequest, SendPhotoRequest}
import stelegram.api.members.MembersService
import stelegram.api.members.domain.requests.{GetChatMemberCountRequest, GetChatMemberRequest}
import stelegram.api.members.domain.responses.GetChatMemberCountResponse
import stelegram.api.session.SessionService
import stelegram.api.session.domain.requests.GetMeRequest
import stelegram.api.session.domain.responses.GetMeResponse
import stelegram.api.text.TextService
import stelegram.api.text.domain.requests.SendMessageRequest
import stelegram.api.text.domain.responses.SendMessageResponse
import stelegram.api.updates.UpdatesService
import stelegram.api.updates.domain.requests.GetUpdatesRequest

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

  test("a service passes its typed request unchanged to another interpreter") {
    val expected = SendMessageRequest(nt.Text("hello"), chatId = Some(nt.ChatId(5)))
    type Trace[A] = (nt.BotMethodName, Boolean)
    val trace = new BotApi[Trace]:
      def call[Q, A](request: Q)(using method: BotMethod[Q, A]): Trace[A] =
        (method.name, request == expected)

    assertEquals(TextService(trace).sendMessage(expected), (nt.BotMethodName("sendMessage"), true))
    assert(typeChecks("summon[BotMethod[SendMessageRequest, SendMessageResponse]]"))
    assert(!typeChecks("summon[BotMethod[SendMessageRequest, GetMeResponse]]"))
  }

  test("method scalars prevent swapping flags and passing untyped media references") {
    assert(typeChecks("SendMessageRequest(nt.Text(\"hi\"), disableNotification = Some(nt.DisableNotification(true)))"))
    assert(!typeChecks("SendMessageRequest(nt.Text(\"hi\"), disableNotification = Some(nt.ProtectContent(true)))"))
    assert(!typeChecks("SendMessageRequest(nt.Text(\"hi\"), disableNotification = Some(true))"))
    assert(!typeChecks("SendPhotoRequest(\"id\")"))
    assert(!typeChecks("GetChatMemberCountResponse(1L)"))
    assert(!typeChecks("""BotMethod[SendMessageRequest, SendMessageResponse]("sendMessage")"""))
  }

  test("fixed request and success values use Telegram literals") {
    val request = CreateChatSubscriptionInviteLinkRequest(nt.ChatId(5), subscriptionPrice = nt.SubscriptionPrice(10))
    assertEquals(request.asJson.hcursor.get[Long]("subscription_period"), Right(2592000L))
    assert(!typeChecks("CreateChatSubscriptionInviteLinkRequest(nt.ChatId(5), 1L, nt.SubscriptionPrice(10))"))
    assert(!typeChecks("SetMyCommandsResponse(false)"))
    assert(Json.obj("result" -> Json.False).as[SetMyCommandsResponse].isLeft)
  }

  test("implicit Circe codecs encode requests and decode Telegram response envelopes") {
    val request = GetChatMemberCountRequest(nt.ChatIdString("@group"))
    assertEquals(request.asJson, Json.obj("chat_id" -> "@group".asJson))
    val envelope = Json.obj("ok" -> true.asJson, "result" -> 42.asJson)
    assertEquals(envelope.as[GetChatMemberCountResponse], Right(GetChatMemberCountResponse(nt.ChatMemberCount(42L))))
  }

  test("incomplete drafts and ephemeral replies with no recipient never reach HTTP") {
    val draft = SendMessageRequest(nt.Text("hello"))
    val reply = draft.copy(chatId = Some(nt.ChatId(5)), replyParameters = Some(bot.ReplyParameters(
      bot.ReplyParameters.Target.Ephemeral(nt.EphemeralMessageId(4))
    )))
    val callback = draft.copy(ephemeralMessageParameters = Some(bot.EphemeralMessageParameters(
      bot.EphemeralMessageParameters.Target.Callback(nt.CallbackQueryId("q"))
    )))
    for
      sent <- Ref.of[IO, Int](0)
      service = TextService(stub(message)(_ => sent.update(_ + 1)))
      missingChat <- service.sendMessage(draft).attempt
      missingUser <- service.sendMessage(reply).attempt
      _ <- service.sendMessage(callback)
      count <- sent.get
    yield
      assert(missingChat.left.exists(_.isInstanceOf[IllegalArgumentException]))
      assert(missingUser.left.exists(_.isInstanceOf[IllegalArgumentException]))
      assertEquals(count, 1)
  }

  test("snake_case wire keys keep digits, literal tags and arbitrary field values intact") {
    val gif = bot.InlineQueryResultCachedMpeg4Gif(
      id = nt.InlineQueryResultCachedMpeg4GifId("camelCase"),
      mpeg4FileId = nt.Mpeg4FileId("f_4"),
      caption = bot.InputCaption.Above(nt.Caption("Hi"), bot.TextFormat.Parsed(nt.ParseMode("HTML")))
    )
    assertEquals(gif.asJson.deepDropNullValues, Json.obj(
      "type" -> "mpeg4_gif".asJson, "id" -> "camelCase".asJson, "mpeg4_file_id" -> "f_4".asJson,
      "caption" -> "Hi".asJson, "parse_mode" -> "HTML".asJson, "show_caption_above_media" -> Json.True
    ))
  }

  test("companions supply method metadata, scalar and union codecs without imports") {
    val method = summon[BotMethod[SendMessageRequest, SendMessageResponse]]
    assertEquals(method.name, nt.BotMethodName("sendMessage"))
    assertEquals(nt.Text("hello").asJson.as[nt.Text], Right(nt.Text("hello")))
    val rich: bot.RichText = bot.RichText.Sequence(Vector(bot.RichText.Plain(nt.Text("hello"))))
    assertEquals(rich.asJson.as[bot.RichText], Right(rich))
    val reaction: bot.ReactionType = bot.ReactionTypeEmoji(emoji = nt.Emoji("👍"))
    assertEquals(reaction.asJson.as[bot.ReactionType], Right(reaction))
    assertEquals(message.as[bot.MessageContent].map(_.messageId), Right(nt.MessageId(19)))
  }

  test("optional collections default to empty without weakening required or malformed fields") {
    val empty = message.as[bot.MessageContent].fold(error => fail(error.getMessage), identity)
    assertEquals(empty.content, bot.MessageContent.Empty)
    assert(empty.entities.isEmpty)
    for value <- List(Json.arr(), Json.Null) do
      assertEquals(message.deepMerge(Json.obj("entities" -> value)).as[bot.MessageContent], Right(empty))
    assert(message.deepMerge(Json.obj("entities" -> Json.arr(Json.obj()))).as[bot.MessageContent].isLeft)
    assert(Json.obj().as[bot.InlineKeyboardMarkup].isLeft)
    assertEquals(bot.InputPollOption(nt.Text("yes")).asJson.deepDropNullValues, Json.obj("text" -> "yes".asJson))
    assertEquals(SetMyCommandsRequest(Vector.empty).asJson.deepDropNullValues, Json.obj("commands" -> Json.arr()))
  }

  test("omitted update filters differ from an explicit reset") {
    assertEquals(GetUpdatesRequest().asJson.deepDropNullValues, Json.obj())
    assertEquals(GetUpdatesRequest(allowedUpdates = Some(Vector.empty)).asJson.deepDropNullValues,
      Json.obj("allowed_updates" -> Json.arr()))
  }

  test("message transformation preserves nested content, chat events and reply markup") {
    val button = bot.InlineKeyboardButton(nt.Text("Open"), bot.InlineKeyboardButton.Action.CallbackData(nt.CallbackData("open")))
    val markup = bot.InlineKeyboardMarkup(Vector(Vector(button)))
    val pinned = message.deepMerge(Json.obj("text" -> "Welcome".asJson, "reply_markup" -> markup.asJson))
    val event = message.deepMerge(Json.obj("message_id" -> 20.asJson, "pinned_message" -> pinned))
    val decoded = event.as[bot.MessageContent].fold(error => fail(error.getMessage), identity)
    assertEquals(decoded.messageId, nt.MessageId(20))
    decoded.content match
      case bot.MessageContent.PinnedMessage(post: bot.MessageContent) =>
        assertEquals(post.text, Some(nt.Text("Welcome")))
        assertEquals(post.replyMarkup, Some(markup))
      case _ => fail("Missing pinned message")
  }

  test("chat transformation preserves settings and rejects missing required fields") {
    val profile = chat.deepMerge(Json.obj("type" -> "supergroup".asJson, "accent_color_id" -> 2.asJson, "max_reaction_count" -> 3.asJson))
    val gifts = bot.AcceptedGiftTypes(
      nt.UnlimitedGifts(true), nt.LimitedGifts(false), nt.UniqueGifts(true),
      nt.PremiumSubscription(false), nt.GiftsFromChannels(true)
    )
    val info = profile.deepMerge(Json.obj("accepted_gift_types" -> gifts.asJson, "slow_mode_delay" -> 30.asJson))
    val decoded = info.as[bot.ChatFullInfo].fold(error => fail(error.getMessage), identity)
    assertEquals(decoded.id, nt.ChatFullInfoId(5000000000L))
    assertEquals(decoded.acceptedGiftTypes, gifts)
    assertEquals(decoded.kind, bot.ChatFullInfo.Kind.Supergroup(slowModeDelay = Some(nt.SlowModeDelay(30))))
    assertEquals(decoded.availableReactions, None)
    val restricted = info.deepMerge(Json.obj("available_reactions" -> Json.arr()))
    assertEquals(restricted.as[bot.ChatFullInfo].map(_.availableReactions), Right(Some(Vector.empty)))
    assert(profile.as[bot.ChatFullInfo].isLeft)
  }

  test("text service encodes optional fields and returns a full message with nested content") {
    val request = SendMessageRequest(
      text = nt.Text("hello"),
      chatId = Some(nt.ChatIdString("@destination")),
      disableNotification = Some(nt.DisableNotification(false)),
      replyMarkup = Some(bot.InlineKeyboardMarkup(Vector(Vector(
        bot.InlineKeyboardButton(nt.Text("go"), bot.InlineKeyboardButton.Action.CallbackData(nt.CallbackData("go")))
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
      assertEquals(response.result.replyToMessage.map(_.messageId.value), Some(19L))
      assertEquals(response.result.entities.map(_.kind), Vector(bot.MessageEntity.Kind.Bold))
    }
  }

  test("commands encode discriminator tags, arrays and numeric chat IDs") {
    val request = SetMyCommandsRequest(
      Vector(bot.BotCommand(nt.Command("help"), nt.Description("Help"))),
      Some(bot.BotCommandScopeChat(chatId = nt.ChatId(-55)))
    )
    val params = Json.obj(
      "commands" -> Json.arr(Json.obj("command" -> "help".asJson, "description" -> "Help".asJson)),
      "scope" -> Json.obj("type" -> "chat".asJson, "chat_id" -> (-55).asJson)
    )
    jsonCall("setMyCommands", params, Json.True)(api => CommandsService(api).setMyCommands(request))
      .map(response => assertEquals(response, SetMyCommandsResponse(true)))
  }

  test("nested rich text keeps Telegram's unwrapped strings, sequences and tags") {
    val rich: bot.RichText = bot.RichText.Sequence(Vector(
      bot.RichText.Plain(nt.Text("Hello ")),
      bot.RichTextBold(text = bot.RichText.Plain(nt.Text("world")))
    ))
    val request = SendMessageRequest(
      text = nt.Text("reply"),
      chatId = Some(nt.ChatId(5)),
      replyParameters = Some(bot.ReplyParameters(
        bot.ReplyParameters.Target.Message(nt.MessageId(7)), quotation = bot.ReplyParameters.Quotation.Rich(Vector(rich))
      ))
    )
    val parts = Json.arr(Json.arr("Hello ".asJson, Json.obj("type" -> "bold".asJson, "text" -> "world".asJson)))
    val params = Json.obj(
      "text" -> "reply".asJson, "chat_id" -> 5.asJson,
      "reply_parameters" -> Json.obj("message_id" -> 7.asJson, "quote_rich_texts" -> parts)
    )
    val quote = Json.obj("text" -> "Hello world".asJson, "position" -> 0.asJson, "rich_texts" -> parts)
    jsonCall("sendMessage", params, message.mapObject(_.add("quote", quote))) { api =>
      TextService(api).sendMessage(request)
    }.map { response =>
      response.result.replyTarget match
        case bot.MessageContent.ReplyTarget.Quoted(value) => assertEquals(value.richTexts, Vector(rich))
        case _ => fail("Missing quote for the unresolved target")
    }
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
      assertEquals(me.result.firstName.value, "Echo")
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
      MediaService(api).sendPhoto(SendPhotoRequest(nt.Media("existing-file"), chatId = Some(nt.ChatId(3))))
    }.map(response => assertEquals(response.result.messageId.value, 19L))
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
      MediaService(api).sendPhoto(SendPhotoRequest(upload, chatId = Some(nt.ChatId(42))))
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
      attachments = Map(nt.AttachmentName("first") -> upload)
    )
    multipart(Json.arr(message, message))(api => MediaService(api).sendMediaGroup(album)).map { wire =>
      assert(wire.contains("name=\"first\""))
      assert(wire.contains("attach://first"))
      assert(wire.contains("\"type\":\"photo\""))
    }
  }

  test("polling preserves the event kind for an edited message") {
    val result = Json.arr(Json.obj("update_id" -> 2.asJson, "edited_message" -> message))
    jsonCall("getUpdates", Json.obj(), result)(api => UpdatesService(api).getUpdates(GetUpdatesRequest()))
      .map { response =>
        val ids = response.result.flatMap(_.event).collect {
          case bot.UpdateEvent.MessageEdited(edited) => edited.messageId.value
        }
        assertEquals(ids, Vector(19L))
      }
  }

  test("an update cannot contain two event fields, even with compatible payloads") {
    val invalid = Json.obj("update_id" -> 1.asJson, "message" -> message, "edited_message" -> message)
    assert(invalid.as[bot.Update].left.exists(_.message.contains("at most one")))
    val invalidBatch = Json.obj("result" -> Json.arr(invalid))
    assert(invalidBatch.as[stelegram.api.updates.domain.responses.GetUpdatesResponse].isLeft)
  }

  test("empty and unknown events preserve their update id while malformed known events fail") {
    val envelope = Json.obj("update_id" -> 42.asJson)
    val empty = Right(bot.Update(nt.UpdateId(42)))
    assertEquals(envelope.as[bot.Update], empty)
    assertEquals(envelope.deepMerge(Json.obj("future_event" -> message)).as[bot.Update], empty)
    assert(envelope.deepMerge(Json.obj("message" -> Json.obj())).as[bot.Update].isLeft)
    assert(Json.obj("message" -> message).as[bot.Update].isLeft)
  }
