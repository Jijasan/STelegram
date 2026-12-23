package stelegram.api

import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.bot.MessageContent.*
import stelegram.api.chatactions.ChatActionsService
import stelegram.api.forwarding.ForwardingService
import stelegram.api.pinnedmessages.PinnedMessagesService
import stelegram.api.queries.QueriesService
import stelegram.api.syntax.*
import stelegram.api.text.TextService
import stelegram.api.text.domain.requests.SendMessageRequest

class SyntaxSuite extends CatsEffectSuite:
  private type Capture[A] = (String, Json)
  private val api = new BotApi[Capture]:
    def call[Q, A](request: Q)(using method: BotMethod[Q, A]): Capture[A] =
      (method.name.value, method.encoder(request).deepDropNullValues)

  private val sender = bot.User(nt.UserId(8), nt.IsBot(false), nt.FirstName("Sam"))
  private val chat = bot.Chat(nt.ChatId(-101), bot.Chat.Kind.Supergroup())

  test("styled interpolators and + preserve UTF-16 offsets and accept typed substitutions") {
    val name = nt.Text("🌍")
    val greeting = tg"Hello, " + bold"$name!" + italic" Welcome"
    assertEquals(greeting.text, nt.Text("Hello, 🌍! Welcome"))
    assertEquals(greeting.entities, Vector(
      bot.MessageEntity(nt.Offset(7), nt.Length(3), bot.MessageEntity.Kind.Bold),
      bot.MessageEntity(nt.Offset(10), nt.Length(8), bot.MessageEntity.Kind.Italic)
    ))
    assertEquals(tg"Hello, " + bold"World!", tg"Hello, ${nt.Text("World!").bold}")
    assert(!typeChecks("""bold"${"untyped"}" """))
  }

  test("services can be summoned from an implicit API or overridden locally") {
    given BotApi[Capture] = api
    val request = SendMessageRequest(nt.Text("hello"))
    assertEquals(TextService[Capture].sendMessage(request)._1, "sendMessage")
    def overrideService(using service: TextService[Capture]) =
      assert(TextService[Capture] eq service)
    overrideService(using TextService(api))
  }
  private val message = bot.MessageContent(
    Identity.Regular(nt.MessageId(7)), Source.Ordinary(chat, Sender.User(sender)), nt.Date(42),
    conversation = Conversation.InChat(Topic.Thread(nt.MessageThreadId(3)))
  )

  test("only the source carries Telegram identity and supports message operations") {
    given BotApi[Capture] = api
    val data: bot.MessageContent.Data = message.content
    assert(typeChecks("""data.text"""))
    assert(!typeChecks("""data.messageId"""))
    assert(!typeChecks("""data.chat"""))
    assert(!typeChecks("""data.from"""))
    assert(typeChecks("""message.reply(nt.Text("ok"))"""))
    assert(!typeChecks("""val original: bot.MessageContent = data"""))
    assert(!typeChecks("""data.reply(nt.Text("ok"))"""))
    assert(!typeChecks("""data.forwardTo(nt.ChatId(42))"""))
    assert(!typeChecks("""data.copyTo(nt.ChatId(42))"""))
    assert(!typeChecks("""data.pin"""))
    assert(!typeChecks("""data.unpin"""))
    assert(!typeChecks("""data.react(nt.Emoji("👍"))"""))
    assert(!typeChecks("""data.clearReaction"""))
  }

  test("interpolation shifts nested entities by UTF-16 offsets and preserves literal text") {
    val who = nt.Text("A🌍").bold
    val url = nt.Url("https://example.org")
    val inner = tg"$who ${nt.Text("docs").link(url)}"
    val formatted = tg"👋 $inner\n${nt.Text("*plain*")}!"
    assertEquals(formatted.text, nt.Text("👋 A🌍 docs\n*plain*!"))
    assertEquals(formatted.entities, Vector(
      bot.MessageEntity(nt.Offset(3), nt.Length(3), bot.MessageEntity.Kind.Bold),
      bot.MessageEntity(nt.Offset(7), nt.Length(4), bot.MessageEntity.Kind.TextLink(url))
    ))
    assertEquals(tg"${nt.Text("").italic}plain".toRequest, SendMessageRequest(nt.Text("plain")))
    assert(!typeChecks("""tg"${"untyped"}" """))
  }

  test("message and chat syntax send formatted text with entity metadata") {
    given TextService[Capture] = TextService(api)
    val name = nt.Text("Sam ").mention(sender)
    val code = nt.Text("42").pre(nt.Language("scala"))
    val formatted = tg"$name$code"
    assertEquals(formatted.entities.map(_.length.value), Vector(3L, 2L))
    assertEquals(formatted.entities.last.offset, nt.Offset(4))
    assertEquals(formatted.entities.head.kind, bot.MessageEntity.Kind.TextMention(sender))
    assertEquals(formatted.entities.last.kind, bot.MessageEntity.Kind.Pre(Some(nt.Language("scala"))))
    val fields = chat.sendMessage(formatted)._2
    assertEquals(fields.hcursor.downField("entities").focus, Some(formatted.entities.asJson.deepDropNullValues))
    assertEquals(message.reply(formatted)._2.hcursor.downField("entities").focus, Some(formatted.entities.asJson.deepDropNullValues))
    assert(!fields.hcursor.downField("parse_mode").succeeded)
  }

  test("reply links to the message while chat.sendMessage sends a standalone message") {
    given TextService[Capture] = TextService(api)
    val fields = Json.obj("chat_id" -> (-101).asJson, "text" -> "ok".asJson)
    val reply = fields.deepMerge(Json.obj("reply_parameters" -> Json.obj("message_id" -> 7.asJson)))
    assertEquals(message.reply(nt.Text("ok")), ("sendMessage", reply))
    assertEquals(chat.sendMessage(nt.Text("ok")), ("sendMessage", fields))
    assert(!typeChecks("""message.reply("ok")"""))
    assert(!typeChecks("""chat.sendMessage("ok")"""))
    assert(!typeChecks("""message.reply(nt.Emoji("ok"))"""))
  }

  test("reply takes its destination from the message and retains custom options") {
    given TextService[Capture] = TextService(api)
    val topic = message.copy(
      conversation = Conversation.InChat(Topic.Forum(nt.MessageThreadId(3))),
      business = Business.Connected(nt.BusinessConnectionId("biz")))
    val request = SendMessageRequest(
      nt.Text("ok"), chatId = Some(nt.ChatId(99)), disableNotification = Some(nt.DisableNotification(true)),
      replyParameters = Some(bot.ReplyParameters(
        bot.ReplyParameters.Target.Message(nt.MessageId(10), Some(nt.ChatId(99))),
        quotation = bot.ReplyParameters.Quotation.Text(nt.Quote("Hi"))
      ))
    )
    assertEquals(topic.reply(request), ("sendMessage", Json.obj(
      "chat_id" -> (-101).asJson, "text" -> "ok".asJson, "disable_notification" -> Json.True,
      "business_connection_id" -> "biz".asJson, "message_thread_id" -> 3.asJson,
      "reply_parameters" -> Json.obj("message_id" -> 7.asJson, "quote" -> "Hi".asJson)
    )))
  }

  test("an ephemeral reply targets the sender and uses the ephemeral identifier") {
    given TextService[Capture] = TextService(api)
    val incoming = message.copy(identity = Identity.Ephemeral(nt.EphemeralMessageId(41)))
    assertEquals(incoming.reply(nt.Text("ok")), ("sendMessage", Json.obj(
      "chat_id" -> (-101).asJson, "text" -> "ok".asJson,
      "ephemeral_message_parameters" -> Json.obj("receiver_user_id" -> 8.asJson),
      "reply_parameters" -> Json.obj("ephemeral_message_id" -> 41.asJson)
    )))
  }

  test("direct replies use the direct topic and fall back to the ephemeral receiver") {
    given TextService[Capture] = TextService(api)
    val source = message.copy(
      identity = Identity.Ephemeral(nt.EphemeralMessageId(23), Some(sender)),
      source = Source.Ordinary(chat),
      conversation = Conversation.InChat(Topic.Direct(bot.DirectMessagesTopic(nt.TopicId(5))))
    )
    assertEquals(source.reply(nt.Text("ok"))._2, Json.obj(
      "chat_id" -> (-101).asJson, "text" -> "ok".asJson, "direct_messages_topic_id" -> 5.asJson,
      "ephemeral_message_parameters" -> Json.obj("receiver_user_id" -> 8.asJson),
      "reply_parameters" -> Json.obj("ephemeral_message_id" -> 23.asJson)
    ))
  }

  test("forward and copy keep source and destination distinct") {
    given ForwardingService[Capture] = ForwardingService(api)
    val source = Json.obj("from_chat_id" -> (-101).asJson, "message_id" -> 7.asJson)
    assertEquals(message.forwardTo(nt.ChatId(42)), ("forwardMessage", source.deepMerge(Json.obj("chat_id" -> 42.asJson))))
    assertEquals(message.copyTo(nt.ChatIdString("@news")), ("copyMessage", source.deepMerge(Json.obj("chat_id" -> "@news".asJson))))
  }

  test("pin and unpin select the same message and business connection") {
    given PinnedMessagesService[Capture] = PinnedMessagesService(api)
    val target = message.copy(business = Business.Connected(nt.BusinessConnectionId("biz")))
    val fields = Json.obj("chat_id" -> (-101).asJson, "message_id" -> 7.asJson, "business_connection_id" -> "biz".asJson)
    assertEquals(target.pin, ("pinChatMessage", fields))
    assertEquals(target.unpin, ("unpinChatMessage", fields))
  }

  test("typing, reacting and clearing a reaction require only the actions service") {
    given ChatActionsService[Capture] = ChatActionsService(api)
    val target = Json.obj("chat_id" -> (-101).asJson, "message_id" -> 7.asJson)
    val emoji = Json.obj("type" -> "emoji".asJson, "emoji" -> "👍".asJson)
    assertEquals(chat.typing, ("sendChatAction", Json.obj("chat_id" -> (-101).asJson, "action" -> "typing".asJson)))
    assertEquals(message.react(nt.Emoji("👍")), ("setMessageReaction", target.deepMerge(Json.obj("reaction" -> Json.arr(emoji)))))
    assertEquals(message.clearReaction, ("setMessageReaction", target.deepMerge(Json.obj("reaction" -> Json.arr()))))
    assert(!typeChecks("""message.react("👍")"""))
  }

  test("callback queries can be acknowledged with or without text") {
    given QueriesService[Capture] = QueriesService(api)
    val query = bot.CallbackQuery(nt.CallbackQueryId("id"), sender, nt.ChatInstance("chat"),
      bot.CallbackQuery.Origin.Inline(nt.InlineMessageId("inline")), bot.CallbackQuery.Payload.Data(nt.Data("hello")))
    val target = Json.obj("callback_query_id" -> "id".asJson)
    assertEquals(query.answer, ("answerCallbackQuery", target))
    assertEquals(query.answer(nt.Text("Done")), ("answerCallbackQuery", target.deepMerge(Json.obj("text" -> "Done".asJson))))
    assert(!typeChecks("""query.answer("Done")"""))
  }
