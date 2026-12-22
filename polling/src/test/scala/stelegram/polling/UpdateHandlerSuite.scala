package stelegram.polling

import cats.Monoid
import cats.data.OptionT
import cats.effect.{IO, Ref}
import cats.syntax.all.*
import munit.CatsEffectSuite
import stelegram.{bot, types}
import stelegram.bot.{Chat, MessageContent, MessageEntity, Update}
import stelegram.bot.UpdateEvent.*
import stelegram.polling.routing.EventSelector
import stelegram.polling.syntax.*
import stelegram.types.{FirstName, IsBot, UserId}
import stelegram.types.{Caption, ChatId, Command, Date, Length, MessageId, Offset, Text, Type, UpdateId, Username}

class UpdateHandlerSuite extends CatsEffectSuite:
  private val update = Update(UpdateId(1))
  private val chat = Chat(ChatId(2), Type("private"))
  private val message = MessageContent(MessageId(1), date = Date(1), chat = chat)
  private val photo = bot.PhotoSize(types.FileId("id"), types.FileUniqueId("unique"), types.Width(10), types.Height(10))

  private def received(
    content: MessageContent.Data = MessageContent.Empty,
    from: Option[bot.User] = None
  ): MessageContent =
    MessageContent(MessageId(1), date = Date(1), chat = chat, from = from, content = content)

  test("the first matching event handler wins, including partial functions") {
    val user = bot.User(UserId(42), IsBot(false), FirstName("Ada"))
    val query = bot.CallbackQuery(types.CallbackQueryId("q"), user, chat_instance = types.ChatInstance("c"))
    val events = List(MessageReceived(message), MessageEdited(message), ChannelPost(message), CallbackQuery(query))
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      received = UpdateHandler.onMessage[IO](m => calls.update(_ :+ s"new ${m.message_id.value}"))
      edited = UpdateHandler.onEditedMessage[IO](m => calls.update(_ :+ s"edit ${m.message_id.value}"))
      callback = UpdateHandler.onCallbackQuery[IO](q => calls.update(_ :+ s"query ${q.id.value}"))
      multiple = UpdateHandler.on[IO] {
        case MessageReceived(_) => calls.update(_ :+ "received")
        case ChannelPost(_) => calls.update(_ :+ "posted")
      }
      combined = received |+| edited |+| callback |+| multiple
      _ <- combined.handle(update)
      _ <- events.traverse_(event => combined.handle(update.copy(event = Some(event))))
      result <- calls.get
    yield assertEquals(result, Vector("new 1", "edit 1", "posted", "query q"))
  }

  test("map can wrap a handler in another effect and keep the original update") {
    val selected = UpdateHandler.default[Option](incoming => Option.when(incoming == update)(()))
    val wrapped = selected.map[IO] { (incoming, run) =>
      OptionT(IO.fromOption(run.value)(new IllegalArgumentException(incoming.update_id.value.toString)))
    }
    for
      _ <- wrapped.handle(update)
      rejected <- wrapped.handle(update.copy(update_id = UpdateId(2))).attempt
    yield assertEquals(rejected.left.map(_.getMessage), Left("2"))
  }

  test("a rejected update never constructs the wrapped action") {
    val unexpected = UpdateHandler.default[IO](_ => fail("filtered handler was evaluated"))
    unexpected.onlyFrom(UserId(1)).run(update).value.map(result => assertEquals(result, None))
  }

  test("sender filters compose and define behavior for messages without a sender") {
    val ada = bot.User(UserId(1), IsBot(false), FirstName("Ada"))
    val bob = bot.User(UserId(2), IsBot(false), FirstName("Bob"))
    val updates = List(
      update.copy(event = Some(MessageReceived(received(from = Some(ada))))),
      update.copy(event = Some(MessageEdited(received(from = Some(bob))))),
      update.copy(event = Some(MessageReceived(message))), update
    )
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      record = UpdateHandler.default[IO](_ => calls.update(_ :+ "Ada"))
      other = UpdateHandler.default[IO](_ => calls.update(_ :+ "other"))
      handler = record.onlyFrom(ada.id) |+| other.exceptFrom(ada.id)
      _ <- updates.traverse_(handler.handle)
      result <- calls.get
    yield assertEquals(result, Vector("Ada", "other", "other", "other"))
  }

  test("left-biased choice is associative and has an identity") {
    def run(group: (UpdateHandler[IO], UpdateHandler[IO], UpdateHandler[IO]) => UpdateHandler[IO]) =
      Ref.of[IO, Vector[Int]](Vector.empty).flatMap { calls =>
        def append(n: Int): UpdateHandler[IO] = UpdateHandler.default[IO](_ => calls.update(_ :+ n))
        val empty = Monoid[UpdateHandler[IO]].empty
        val handler = empty |+| group(append(1).filter(_ => false), append(2), append(3)) |+| empty
        handler.handle(update) *> calls.get
      }
    for
      left <- run((a, b, c) => (a |+| b) |+| c)
      right <- run((a, b, c) => a |+| (b |+| c))
    yield
      assertEquals(left, Vector(2))
      assertEquals(right, left)
  }

  test("a successful no-op accepts the update without constructing the fallback") {
    val first = UpdateHandler.default[IO](_ => IO.unit)
    val handler = first.orElse(fail("fallback was constructed"))
    handler.run(update).value.map(result => assertEquals(result, Some(())))
  }

  test("first skips a long list of misses and leaves later actions unevaluated") {
    val misses = List.fill(10000)(UpdateHandler.empty[IO])
    val accept = UpdateHandler.default[IO](_ => IO.unit)
    val unexpected = UpdateHandler.default[IO](_ => fail("already handled"))
    val stack = UpdateHandler.first[IO]((misses ++ List(accept, unexpected))*)
    stack.run(update).value.map(result => assertEquals(result, Some(())))
  }

  test("selectors combine non-message payloads and project them to a shared type") {
    val ada = bot.User(UserId(1), IsBot(false), FirstName("Ada"))
    val bob = bot.User(UserId(2), IsBot(false), FirstName("Bob"))
    val callback = bot.CallbackQuery(types.CallbackQueryId("q"), ada, chat_instance = types.ChatInstance("c"))
    val inlineQuery = bot.InlineQuery(types.InlineQueryId("i"), bob, types.Query("x"), types.OffsetString(""))
    val queries: EventSelector[bot.CallbackQuery | bot.InlineQuery] =
      UpdateHandler.onCallbackQuery | UpdateHandler.onInlineQuery
    val authors: EventSelector[UserId] = queries.map {
      case q: bot.CallbackQuery => q.from.id
      case q: bot.InlineQuery => q.from.id
    }
    val events = List(CallbackQuery(callback), InlineQuery(inlineQuery), MessageReceived(message))
    for
      calls <- Ref.of[IO, Vector[UserId]](Vector.empty)
      selected = authors.filter(_ != bob.id) | UpdateHandler.onInlineQuery.map(_.from.id)
      handler = selected[IO](id => calls.update(_ :+ id))
      results <- events.traverse(e => handler.run(update.copy(event = Some(e))).value)
      actual <- calls.get
    yield
      assertEquals(results, List(Some(()), Some(()), None))
      assertEquals(actual, Vector(ada.id, bob.id))
  }

  test("message selectors share callbacks, command checks and sender filters") {
    val incoming = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage
    val author = bot.User(UserId(3), IsBot(false), FirstName("Ada"))
    val plain = received(MessageContent.Text(Text("hi")), Some(author))
    val command = received(MessageContent.Text(Text("/start arg"),
      Vector(MessageEntity(Type("bot_command"), Offset(0), Length(6)))), Some(author))
    val events = List(MessageReceived(command), BusinessMessage(command), BusinessMessage(plain),
      MessageReceived(plain), MessageEdited(plain), BusinessMessage(message))
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      start = incoming.command[IO](Command("start"))(m => calls.update(_ :+ m.text.fold("")(_.value)))
      echo = incoming.noCommand[IO](_ => calls.update(_ :+ "echo")).onlyFrom(author.id)
      remaining = incoming[IO](_ => calls.update(_ :+ "other sender"))
      fallback = UpdateHandler.default[IO](_ => calls.update(_ :+ "other event"))
      handler = UpdateHandler.first(start, echo, remaining, fallback)
      _ <- events.traverse_(event => handler.handle(update.copy(event = Some(event))))
      actual <- calls.get
    yield assertEquals(actual, Vector("/start arg", "/start arg", "echo", "echo", "other event", "other sender"))
  }

  test("overlapping message selectors run the callback once") {
    val selected = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage | UpdateHandler.onMessage
    for
      calls <- Ref.of[IO, Int](0)
      handler = selected[IO](_ => calls.update(_ + 1))
      _ <- handler.handle(update.copy(event = Some(MessageReceived(message))))
      count <- calls.get
    yield assertEquals(count, 1)
  }

  test("an effectful refusal reaches the next handler exactly once") {
    for
      calls <- Ref.of[IO, Vector[Int]](Vector.empty)
      decline: UpdateHandler[IO] = _ => OptionT(calls.update(_ :+ 1).as(none[Unit]))
      accept = UpdateHandler.default[IO](_ => calls.update(_ :+ 2))
      result <- decline.orElse(accept).run(update).value
      actual <- calls.get
    yield
      assertEquals(result, Some(()))
      assertEquals(actual, Vector(1, 2))
  }

  test("a failed action propagates the error without trying the next handler") {
    val failure = new RuntimeException("failed")
    val fail = UpdateHandler.default[IO](_ => IO.raiseError(failure))
    for
      called <- Ref.of[IO, Boolean](false)
      next = UpdateHandler.default[IO](_ => called.set(true))
      result <- (fail |+| next).handle(update).attempt
      ran <- called.get
    yield
      assertEquals(result, Left(failure))
      assert(!ran)
  }

  test("command routing keeps the source separate and rebases text formatting across the prefix and emoji") {
    val prefix = "/echo@MyBot \t\n"
    val body = "🌍 link /next  "
    val link = MessageEntity(Type("text_link"), Offset(3), Length(4), url = Some(types.Url("https://example.org")))
    val next = MessageEntity(Type("bot_command"), Offset(8), Length(5))
    val original = MessageContent(MessageId(2), date = Date(1), chat = chat,
      reply_to_message = Some(message),
      content = MessageContent.Text(Text(prefix + body), Vector(
        MessageEntity(Type("bold"), Offset(0), Length(prefix.length + 2)),
        MessageEntity(Type("bot_command"), Offset(0), Length(11)),
        MessageEntity(Type("italic"), Offset(1), Length(4)),
        link.copy(offset = Offset(prefix.length + 3)),
        next.copy(offset = Offset(prefix.length + 8))
      ))
    )
    val expected = MessageContent.Text(Text(body), Vector(
      MessageEntity(Type("bold"), Offset(0), Length(2)), link, next
    ))
    val handler = UpdateHandler.command[IO](Command("echo"), Some(Username("mybot"))) { (source, args) =>
      IO {
        assert(source eq original)
        assertEquals(source.reply_to_message, Some(message))
        assertEquals(args.text, Some(Text(body)))
        assertEquals(args, expected)
      }
    }
    handler.run(update.copy(event = Some(MessageReceived(original)))).value.assertEquals(Some(()))
  }

  test("caption commands retain media and rebase only the caption entities") {
    val caption = MessageContent.Caption.Above(Caption("/save  📦"), Vector(
      MessageEntity(Type("bot_command"), Offset(0), Length(5)),
      MessageEntity(Type("bold"), Offset(7), Length(2))
    ))
    val image: MessageContent.Photo = MessageContent.Photo(Vector(photo), Some(caption), has_media_spoiler = Some(true))
    val original = MessageContent(MessageId(1), date = Date(1), chat = chat,
      business_connection_id = Some(types.BusinessConnectionId("business")),
      content = image
    )
    val trimmed = MessageContent.Caption.Above(Caption("📦"), Vector(MessageEntity(Type("bold"), Offset(0), Length(2))))
    val expected: MessageContent.Data = image.copy(caption = Some(trimmed))
    val incoming = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage
    val handler = incoming.command[IO](Command("save")) { (source: MessageContent, args: MessageContent.Data) =>
      IO {
        assert(source eq original)
        assertEquals(args.caption, Some(Caption("📦")))
        assertEquals(args.caption_entities, trimmed.entities)
        assertEquals(args, expected)
      }
    }
    handler.run(update.copy(event = Some(BusinessMessage(original)))).value.assertEquals(Some(()))
  }

  test("commands without arguments still match and leave empty text or caption absent") {
    val command = Vector(MessageEntity(Type("bot_command"), Offset(0), Length(5)))
    val image: MessageContent.Photo = MessageContent.Photo(Vector(photo))
    val inputs = List(
      received(MessageContent.Text(Text("/help \t "), command)) -> MessageContent.Empty,
      received(image.copy(caption = Some(MessageContent.Caption.Below(Caption("/help"), command)))) -> image
    )
    inputs.traverse_ { (input, expected) =>
      val handler = UpdateHandler.command[IO](Command("help")) { (_, args) =>
        IO(assertEquals(args, expected))
      }
      handler.run(update.copy(event = Some(MessageReceived(input)))).value.assertEquals(Some(()))
    }
  }

  test("only the leading command runs, respecting bot usernames and preserving arguments") {
    def entity(start: Long, length: Long) = MessageEntity(Type("bot_command"), Offset(start), Length(length))
    def text(body: String, commands: MessageEntity*) =
      received(MessageContent.Text(Text(body), commands.toVector))
    val messages = List(
      text("/start /help", entity(0, 6), entity(7, 5)),
      text("/help@MyBot  🌍", entity(0, 11)),
      text("/start@other", entity(0, 12)),
      text("/unknown", entity(0, 8)),
      text("see /help", entity(4, 5)),
      text("hello"),
      received(MessageContent.Photo(Vector(photo), Some(MessageContent.Caption.Below(Caption("/start"), Vector(entity(0, 6))))))
    )
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      start = UpdateHandler.command[IO](Command("start")) { (_, args) =>
        calls.update(_ :+ s"start ${args.text.fold("")(_.value)}")
      }
      help = UpdateHandler.command[IO](Command("help"), Some(Username("mybot"))) { (_, args) =>
        calls.update(_ :+ s"help ${args.text.fold("")(_.value)}")
      }
      plain = UpdateHandler.noCommand[IO](_ => calls.update(_ :+ "plain"))
      fallback = UpdateHandler.default[IO](_ => calls.update(_ :+ "fallback"))
      handler = start |+| help |+| plain |+| fallback
      _ <- handler.handle(update)
      _ <- handler.handle(update.copy(event = Some(MessageEdited(messages.head))))
      _ <- handler.handle(update.copy(event = Some(ChannelPost(message))))
      _ <- messages.traverse_(msg => handler.handle(update.copy(event = Some(MessageReceived(msg)))))
      actual <- calls.get
    yield assertEquals(actual, Vector(
      "fallback", "fallback", "fallback", "start /help", "help 🌍",
      "fallback", "fallback", "plain", "plain", "start "
    ))
  }
