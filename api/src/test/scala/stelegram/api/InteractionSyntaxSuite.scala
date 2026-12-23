package stelegram.api

import cats.effect.{IO, Ref}
import io.circe.Json
import io.circe.jawn.parse
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.api.syntax.*
import stelegram.bot.MessageContent.*

class InteractionSyntaxSuite extends CatsEffectSuite:
  private enum Vote derives CallbackCodec:
    case Yes, No

  private val chat = bot.Chat(nt.ChatId(-101), bot.Chat.Kind.Supergroup())
  private val privateChat = bot.Chat(nt.ChatId(8), bot.Chat.Kind.Private())
  private val message = bot.MessageContent(
    Identity.Regular(nt.MessageId(7)), Source.Ordinary(chat), nt.Date(42),
    business = Business.Connected(nt.BusinessConnectionId("biz")),
    conversation = Conversation.InChat(Topic.Forum(nt.MessageThreadId(3)))
  )
  private val yes = nt.Text("Yes")
  private val no = nt.Text("No")
  private val question = nt.Question("Ready?")
  private val keys = keyboard.row(yes.callback(Vote.Yes), no.callback(Vote.No))
  private val survey = poll(question, yes, no)

  private def capture(run: BotApi[IO] ?=> IO[Unit]): IO[Vector[(String, Json)]] =
    Ref.of[IO, Vector[(String, Json)]](Vector.empty).flatMap { calls =>
      given BotApi[IO] with
        def call[Q, A](request: Q)(using method: BotMethod[Q, A]): IO[A] =
          calls.update(_ :+ (method.name.value, method.encoder(request).deepDropNullValues)) *>
            IO.fromEither(parse("""{"result":{"message_id":9,"date":42,"chat":{"id":-101,"type":"supergroup"},"text":"ok"}}""")
              .flatMap(method.decoder.decodeJson))
      run *> calls.get
    }

  test("inline rows keep button order, typed tags and formatted replies") {
    val menu = keys.row(nt.Text("Docs").url(nt.Url("https://core.telegram.org")))
    capture(message.reply[IO](bold"Ready?", menu).void).map { calls =>
      assertEquals(calls.map(_._1), Vector("sendMessage"))
      assertEquals(Right(calls.head._2), parse("""{
        "chat_id":-101,"text":"Ready?","message_thread_id":3,"business_connection_id":"biz",
        "reply_parameters":{"message_id":7},"entities":[{"type":"bold","offset":0,"length":6}],
        "reply_markup":{"inline_keyboard":[[{"text":"Yes","callback_data":"Vote:Yes"},
          {"text":"No","callback_data":"Vote:No"}],[{"text":"Docs","url":"https://core.telegram.org"}]]}
      }"""))
    }
  }

  test("reply keyboards mix plain labels and requests without inline actions") {
    val keys = replyKeyboard.row(yes, no).row(nt.Text("Phone").requestContact, nt.Text("GPS").requestLocation)
      .resized.oneTime.placeholder(nt.InputFieldPlaceholder("Choose"))
    assert(!typeChecks("replyKeyboard.row(yes.callback(Vote.Yes))"))
    assert(!typeChecks("keyboard.row(yes.requestContact)"))
    assert(!typeChecks("keyboard.row()"))
    assert(!typeChecks("""yes.callback("abc")"""))
    capture(privateChat.sendMessage[IO](yes, keys).void).map { calls =>
      assertEquals(calls.head._2.hcursor.downField("reply_markup").focus, parse("""{
        "keyboard":[[{"text":"Yes"},{"text":"No"}],[{"text":"Phone","request_contact":true},
          {"text":"GPS","request_location":true}]],"resize_keyboard":true,"one_time_keyboard":true,
        "input_field_placeholder":"Choose"
      }""").toOption)
    }
  }

  test("clipboard buttons count characters and reply keyboards can be removed") {
    val value = nt.Text("🌍" * 256)
    val copy = keyboard.row(yes.copyText(value)).build
    assertEquals(copy.toOption.map(_.inlineKeyboard.head.head.action).collect {
      case bot.InlineKeyboardButton.Action.CopyText(button) => button.text
    }, Some(value))
    assert(keyboard.row(yes.copyText(nt.Text(""))).build.isLeft)
    assert(keyboard.row(yes.copyText(nt.Text("x" * 257))).build.isLeft)
    capture(privateChat.sendMessage[IO](no, replyKeyboard.remove).void).map { calls =>
      assertEquals(calls.head._2.hcursor.downField("reply_markup").get[Boolean]("remove_keyboard").toOption, Some(true))
    }
  }

  test("callback limits use UTF-8 bytes, including astral characters") {
    def raw(value: String) = keyboard.row(yes.callback(nt.CallbackData(value)))
    assert(raw("🌍" * 16).build.isRight)
    assert(raw("🌍" * 16 + "!").build.isLeft)
    assert(raw("").build.isLeft)
    assert(replyKeyboard.row(yes).placeholder(nt.InputFieldPlaceholder("")).build.isLeft)
  }

  test("public multiple-choice poll sends the native method with an optional keyboard") {
    val draft = survey.publicVotes.multipleAnswers.shuffle.openFor(nt.OpenPeriod(60)).withKeyboard(keys)
    capture(chat.sendPoll[IO](draft).void).map { calls =>
      assertEquals(calls.map(_._1), Vector("sendPoll"))
      assertEquals(Right(calls.head._2), parse("""{
        "chat_id":-101,"question":"Ready?","options":[{"text":"Yes"},{"text":"No"}],
        "is_anonymous":false,"allows_multiple_answers":true,"shuffle_options":true,"open_period":60,
        "reply_markup":{"inline_keyboard":[[{"text":"Yes","callback_data":"Vote:Yes"},{"text":"No","callback_data":"Vote:No"}]]}
      }"""))
    }
  }

  test("quizzes infer ordered answer IDs from marks, including repeated text, and keep the reply target") {
    val quiz = poll.quiz(question, nt.Explanation("Two marks"), yes.correct, yes, no.correct)
    capture(message.reply[IO](quiz).void).map { calls =>
      assertEquals(Right(calls.head._2), parse("""{
        "chat_id":-101,"question":"Ready?","options":[{"text":"Yes"},{"text":"Yes"},{"text":"No"}],
        "type":"quiz","correct_option_ids":[0,2],"allows_multiple_answers":true,"explanation":"Two marks",
        "message_thread_id":3,"business_connection_id":"biz","reply_parameters":{"message_id":7}
      }"""))
    }
  }

  test("poll validation follows text, count, explanation and duration boundaries") {
    def valid(draft: PollDraft) = draft.toRequest(chat.id).isRight
    assert(valid(poll(nt.Question("🌍" * 300), nt.Text("🌍" * 100))))
    assert(valid(poll(question, yes, Vector.fill(11)(no)*)))
    assert(!valid(poll(question, yes, Vector.fill(12)(no)*)))
    assert(!valid(poll(nt.Question(""), yes)))
    assert(!valid(poll(nt.Question("?" * 301), yes)))
    assert(!valid(poll(question, nt.Text(""))))
    assert(!valid(poll(question, nt.Text("x" * 101))))
    assert(!valid(poll.quiz(question, yes, no)))
    assert(!valid(poll.quiz(question, nt.Explanation("x" * 201), yes.correct)))
    assert(!valid(poll.quiz(question, nt.Explanation("\n\n\n"), yes.correct)))
    assert(valid(poll.quiz(question, yes, no.correct)))
    assert(!typeChecks("poll(question, yes.correct, no)"))
    assert(!valid(survey.openFor(nt.OpenPeriod(4))))
    assert(valid(survey.openFor(nt.OpenPeriod(5))))
    assert(valid(survey.openFor(nt.OpenPeriod(2628000))))
    assert(!valid(survey.openFor(nt.OpenPeriod(2628001))))
  }

  test("invalid layouts, quizzes and unsupported poll targets fail in IO before any API call") {
    val bad = keyboard.row(yes.callback(nt.CallbackData("")))
    val temporary = message.copy(identity = Identity.Ephemeral(nt.EphemeralMessageId(41)))
    val direct = message.copy(conversation = Conversation.InChat(Topic.Direct(bot.DirectMessagesTopic(nt.TopicId(5)))))
    def rejected[A](effect: IO[A]) = effect.attempt.map(result => assert(result.left.exists(_.isInstanceOf[IllegalArgumentException])))
    capture {
      rejected(message.reply[IO](yes, bad)) *>
        rejected(chat.sendPoll[IO](survey.withKeyboard(bad))) *>
        rejected(chat.sendPoll[IO](poll.quiz(question, yes))) *>
        rejected(temporary.reply[IO](survey)) *>
        rejected(direct.reply[IO](survey))
    }.map(calls => assertEquals(calls, Vector.empty))
  }
