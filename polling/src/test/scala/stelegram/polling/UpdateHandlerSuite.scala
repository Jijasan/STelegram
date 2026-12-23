package stelegram.polling

import cats.Monoid
import cats.data.OptionT
import cats.effect.{IO, Ref}
import cats.syntax.all.*
import munit.CatsEffectSuite
import stelegram.{bot, types}
import stelegram.api.syntax.*
import stelegram.bot.UpdateEvent.*
import stelegram.bot.MessageContent.{Business, Conversation, Identity}
import stelegram.polling.routing.EventSelector
import stelegram.polling.syntax.*

class UpdateHandlerSuite extends CatsEffectSuite:
  private enum Vote derives CallbackCodec:
    case Yes, No

  private val update = bot.Update(types.UpdateId(1))
  private val chat = bot.Chat(types.ChatId(2), bot.Chat.Kind.Private())
  private val message = bot.MessageContent(Identity.Regular(types.MessageId(1)), date = types.Date(1), chat = chat)
  private val photo = bot.PhotoSize(types.FileId("id"), types.FileUniqueId("unique"), types.Width(10), types.Height(10))

  private def received(
    content: bot.MessageContent.Data = bot.MessageContent.Empty,
    from: Option[bot.User] = None
  ): bot.MessageContent =
    val sender = from.fold[bot.MessageContent.Sender](bot.MessageContent.Sender.Unknown)(bot.MessageContent.Sender.User(_))
    message.copy(source = bot.MessageContent.Source.Ordinary(chat, sender), content = content)

  test("the first matching event handler wins, including partial functions") {
    val user = bot.User(types.UserId(42), types.IsBot(false), types.FirstName("Ada"))
    val query = bot.CallbackQuery(types.CallbackQueryId("q"), user, types.ChatInstance("c"),
      bot.CallbackQuery.Origin.Inline(types.InlineMessageId("inline")), bot.CallbackQuery.Payload.Data(types.Data("hello")))
    val events = List(MessageReceived(message), MessageEdited(message), ChannelPost(message), CallbackQuery(query))
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      received = UpdateHandler.onMessage[IO](m => calls.update(_ :+ s"new ${m.messageId.value}"))
      edited = UpdateHandler.onEditedMessage[IO](m => calls.update(_ :+ s"edit ${m.messageId.value}"))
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

  test("a typed callback preserves the query, with other tags, malformed data and games falling through") {
    val user = bot.User(types.UserId(42), types.IsBot(false), types.FirstName("Ada"))
    val query = bot.CallbackQuery(types.CallbackQueryId("q"), user, types.ChatInstance("c"),
      bot.CallbackQuery.Origin.Inline(types.InlineMessageId("inline")), bot.CallbackQuery.Payload.Data(types.Data("hello")))
    val votes = UpdateHandler.onCallbackQuery.decode[Vote]
    val events = List("Vote:Yes", "Vote:No", "Other:Yes", "Vote:Maybe").map { payload =>
      query.copy(payload = bot.CallbackQuery.Payload.Data(types.Data(payload)))
    } :+ query.copy(payload = bot.CallbackQuery.Payload.GameShortName(types.GameShortName("play")))
    for
      calls <- Ref.of[IO, Vector[(bot.CallbackQuery, Option[Vote])]](Vector.empty)
      matches = votes[IO] { (q, vote) => calls.update(_ :+ (q -> Some(vote))) }
      fallback = UpdateHandler.onCallbackQuery[IO](q => calls.update(_ :+ (q -> None)))
      _ <- events.traverse_(q => (matches |+| fallback).handle(update.copy(event = Some(CallbackQuery(q)))))
      result <- calls.get
    yield assertEquals(result, events.toVector.zip(Vector(Some(Vote.Yes), Some(Vote.No), None, None, None)))
  }

  test("custom callback tags work for cases carrying a payload") {
    final case class Page(id: types.MessageId)
    given CallbackCodec[Page] = CallbackCodec.instance[Page](page => types.CallbackData(s"page:${page.id.value}")) {
      data => data.value match
        case s"page:$id" => id.toLongOption.map(n => Page(types.MessageId(n)))
        case _ => None
    }
    val page = Page(types.MessageId(42))
    val button = keyboard.row(types.Text("Next").callback(page)).build
    val codec = summon[CallbackCodec[Page]]
    val decoded = button.toOption.map(_.inlineKeyboard.head.head.action).collect {
      case bot.InlineKeyboardButton.Action.CallbackData(tag) => types.Data(tag.value)
    }.flatMap(codec.decode)
    assertEquals(decoded, Some(page))
    assertEquals(codec.decode(types.Data("page:broken")), None)
    assertEquals(codec.decode(types.Data("42")), None)
  }

  test("map can wrap a handler in another effect and keep the original update") {
    val selected = UpdateHandler.default[Option](incoming => Option.when(incoming == update)(()))
    val wrapped = selected.map[IO] { (incoming, run) =>
      OptionT(IO.fromOption(run.value)(new IllegalArgumentException(incoming.updateId.value.toString)))
    }
    for
      _ <- wrapped.handle(update)
      rejected <- wrapped.handle(update.copy(updateId = types.UpdateId(2))).attempt
    yield assertEquals(rejected.left.map(_.getMessage), Left("2"))
  }

  test("a rejected update never constructs the wrapped action") {
    val unexpected = UpdateHandler.default[IO](_ => fail("filtered handler was evaluated"))
    unexpected.onlyFrom(types.UserId(1)).run(update).value.map(result => assertEquals(result, None))
  }

  test("sender filters compose and define behavior for messages without a sender") {
    val ada = bot.User(types.UserId(1), types.IsBot(false), types.FirstName("Ada"))
    val bob = bot.User(types.UserId(2), types.IsBot(false), types.FirstName("Bob"))
    val byChat = message.copy(source = bot.MessageContent.Source.Ordinary(chat, bot.MessageContent.Sender.Chat(chat, Some(ada))))
    val updates = List(
      update.copy(event = Some(MessageReceived(byChat))),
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
    yield assertEquals(result, Vector("other", "Ada", "other", "other", "other"))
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
    val ada = bot.User(types.UserId(1), types.IsBot(false), types.FirstName("Ada"))
    val bob = bot.User(types.UserId(2), types.IsBot(false), types.FirstName("Bob"))
    val callback = bot.CallbackQuery(types.CallbackQueryId("q"), ada, types.ChatInstance("c"),
      bot.CallbackQuery.Origin.Inline(types.InlineMessageId("inline")), bot.CallbackQuery.Payload.Data(types.Data("hello")))
    val inlineQuery = bot.InlineQuery(types.InlineQueryId("i"), bob, types.Query("x"), types.OffsetString(""))
    val queries: EventSelector[bot.CallbackQuery | bot.InlineQuery] =
      UpdateHandler.onCallbackQuery | UpdateHandler.onInlineQuery
    val authors: EventSelector[types.UserId] = queries.map {
      case q: bot.CallbackQuery => q.from.id
      case q: bot.InlineQuery => q.from.id
    }
    val events = List(CallbackQuery(callback), InlineQuery(inlineQuery), MessageReceived(message))
    for
      calls <- Ref.of[IO, Vector[types.UserId]](Vector.empty)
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
    val author = bot.User(types.UserId(3), types.IsBot(false), types.FirstName("Ada"))
    val plain = received(bot.MessageContent.Text(types.Text("hi")), Some(author))
    val command = received(bot.MessageContent.Text(types.Text("/start arg"),
      Vector(bot.MessageEntity(types.Offset(0), types.Length(6), bot.MessageEntity.Kind.BotCommand))), Some(author))
    val events = List(MessageReceived(command), BusinessMessage(command), BusinessMessage(plain),
      MessageReceived(plain), MessageEdited(plain), BusinessMessage(message))
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      start = incoming.command[IO](types.Command("start"))(m => calls.update(_ :+ m.text.fold("")(_.value)))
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
    val link = bot.MessageEntity(types.Offset(3), types.Length(4), bot.MessageEntity.Kind.TextLink(types.Url("https://example.org")))
    val next = bot.MessageEntity(types.Offset(8), types.Length(5), bot.MessageEntity.Kind.BotCommand)
    val original = message.copy(identity = Identity.Regular(types.MessageId(2)),
      conversation = Conversation.InChat(target = bot.MessageContent.ReplyTarget.Local(message)),
      content = bot.MessageContent.Text(types.Text(prefix + body), Vector(
        bot.MessageEntity(types.Offset(0), types.Length(prefix.length + 2), bot.MessageEntity.Kind.Bold),
        bot.MessageEntity(types.Offset(0), types.Length(11), bot.MessageEntity.Kind.BotCommand),
        bot.MessageEntity(types.Offset(1), types.Length(4), bot.MessageEntity.Kind.Italic),
        link.copy(offset = types.Offset(prefix.length + 3)),
        next.copy(offset = types.Offset(prefix.length + 8))
      ))
    )
    val expected = bot.MessageContent.Text(types.Text(body), Vector(
      bot.MessageEntity(types.Offset(0), types.Length(2), bot.MessageEntity.Kind.Bold), link, next
    ))
    val handler = UpdateHandler.command[IO](types.Command("echo"), Some(types.Username("mybot"))) { (source, args) =>
      IO {
        assert(source eq original)
        assertEquals(source.replyToMessage, Some(message))
        assertEquals(args.text, Some(types.Text(body)))
        assertEquals(args, expected)
      }
    }
    handler.run(update.copy(event = Some(MessageReceived(original)))).value.assertEquals(Some(()))
  }

  test("caption commands retain media and rebase only the caption entities") {
    val caption = bot.MessageContent.Caption.Above(types.Caption("/save  📦"), Vector(
      bot.MessageEntity(types.Offset(0), types.Length(5), bot.MessageEntity.Kind.BotCommand),
      bot.MessageEntity(types.Offset(7), types.Length(2), bot.MessageEntity.Kind.Bold)
    ))
    val image: bot.MessageContent.Photo = bot.MessageContent.Photo(
      Vector(photo), Some(caption), spoiler = bot.MessageContent.Spoiler.Hidden,
      album = bot.MessageContent.Album.Grouped(types.MediaGroupId("album"))
    )
    val original = message.copy(
      business = Business.Connected(types.BusinessConnectionId("business")),
      content = image
    )
    val trimmed = bot.MessageContent.Caption.Above(types.Caption("📦"), Vector(bot.MessageEntity(types.Offset(0), types.Length(2), bot.MessageEntity.Kind.Bold)))
    val expected: bot.MessageContent.Data = image.copy(caption = Some(trimmed))
    val incoming = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage
    val handler = incoming.command[IO](types.Command("save")) { (source: bot.MessageContent, args: bot.MessageContent.Data) =>
      IO {
        assert(source eq original)
        assertEquals(args.caption, Some(types.Caption("📦")))
        assertEquals(args.captionEntities, trimmed.entities)
        assertEquals(args.mediaGroupId, Some(types.MediaGroupId("album")))
        assertEquals(args, expected)
      }
    }
    handler.run(update.copy(event = Some(BusinessMessage(original)))).value.assertEquals(Some(()))
  }

  test("commands without arguments still match and leave empty text or caption absent") {
    val command = Vector(bot.MessageEntity(types.Offset(0), types.Length(5), bot.MessageEntity.Kind.BotCommand))
    val image: bot.MessageContent.Photo = bot.MessageContent.Photo(Vector(photo))
    val inputs = List(
      received(bot.MessageContent.Text(types.Text("/help \t "), command)) -> bot.MessageContent.Empty,
      received(image.copy(caption = Some(bot.MessageContent.Caption.Below(types.Caption("/help"), command)))) -> image
    )
    inputs.traverse_ { (input, expected) =>
      val handler = UpdateHandler.command[IO](types.Command("help")) { (_, args) =>
        IO(assertEquals(args, expected))
      }
      handler.run(update.copy(event = Some(MessageReceived(input)))).value.assertEquals(Some(()))
    }
  }

  test("only the leading command runs, respecting bot usernames and preserving arguments") {
    def entity(start: Long, length: Long) = bot.MessageEntity(types.Offset(start), types.Length(length), bot.MessageEntity.Kind.BotCommand)
    def text(body: String, commands: bot.MessageEntity*) =
      received(bot.MessageContent.Text(types.Text(body), commands.toVector))
    val messages = List(
      text("/start /help", entity(0, 6), entity(7, 5)),
      text("/help@MyBot  🌍", entity(0, 11)),
      text("/start@other", entity(0, 12)),
      text("/unknown", entity(0, 8)),
      text("see /help", entity(4, 5)),
      text("hello"),
      received(bot.MessageContent.Photo(Vector(photo), Some(bot.MessageContent.Caption.Below(types.Caption("/start"), Vector(entity(0, 6))))))
    )
    for
      calls <- Ref.of[IO, Vector[String]](Vector.empty)
      start = UpdateHandler.command[IO](types.Command("start")) { (_, args) =>
        calls.update(_ :+ s"start ${args.text.fold("")(_.value)}")
      }
      help = UpdateHandler.command[IO](types.Command("help"), Some(types.Username("mybot"))) { (_, args) =>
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
