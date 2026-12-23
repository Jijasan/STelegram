package stelegram.polling

import cats.data.ReaderT
import cats.effect.{IO, Ref}
import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import org.http4s.Response
import stelegram.example.lunch.{LunchBot, LunchHandler, PollReplies}

class LunchBotSuite extends CatsEffectSuite:
  import PollingFixture.*

  private val config = settings.copy(allowedUpdates = LunchBot.allowedUpdates)
  private val privateChat = Json.obj("id" -> 5000000000L.asJson, "type" -> "private".asJson)
  private val source = message.deepMerge(Json.obj("chat" -> privateChat))
  private val clicked = success(Json.True)

  private def exercise(replies: Response[IO]*): IO[Vector[Call]] =
    for
      open <- Ref.of[IO, PollReplies.Open](Map.empty)
      run <- simulate(replies.toList, config, LunchHandler.routes[IO](open.mapK(ReaderT.liftK[IO, BotInfo])))
    yield
      assertEquals(run.error, None)
      assert(run.released)
      assertEquals(run.calls.take(2), Vector(getMe, poll(None, config)))
      run.calls.drop(2)

  private def click(id: Long, tag: String, origin: Json = source): Json =
    Json.obj("update_id" -> id.asJson, "callback_query" -> Json.obj(
      "id" -> s"click-$id".asJson, "from" -> sender, "message" -> origin,
      "chat_instance" -> "chat".asJson, "data" -> tag.asJson
    ))

  private def answer(id: Long, choices: Vector[Int], user: Json = sender): Json =
    Json.obj("update_id" -> id.asJson, "poll_answer" -> Json.obj(
      "poll_id" -> "lunch".asJson, "user" -> user, "option_ids" -> choices.asJson,
      "option_persistent_ids" -> choices.map(i => s"option-$i").asJson
    ))

  private val lunch = Json.obj(
    "id" -> "lunch".asJson, "question" -> "Lunch?".asJson, "total_voter_count" -> 1.asJson,
    "is_closed" -> Json.False, "is_anonymous" -> Json.False, "type" -> "regular".asJson,
    "allows_multiple_answers" -> Json.True, "allows_revoting" -> Json.True, "members_only" -> Json.False,
    "options" -> Vector("Pizza", "Soup", "Salad").zipWithIndex.map { (text, i) =>
      Json.obj("persistent_id" -> s"option-$i".asJson, "text" -> text.asJson, "voter_count" -> 1.asJson)
    }.asJson
  )

  private def sentPoll(value: Json) =
    success(source.mapObject(_.remove("text").add("poll", value)))

  test("start shows a reply keyboard, its text opens the inline menu, and Hide keyboard removes it") {
    val command = Json.obj("type" -> "bot_command".asJson, "offset" -> 0.asJson, "length" -> 6.asJson)
    val start = source.deepMerge(Json.obj("text" -> "/start".asJson, "entities" -> Json.arr(command)))
    def label(value: String) = source.deepMerge(Json.obj("text" -> value.asJson))
    val updates = batch(update(1, start), update(2, label("Lunch menu")), update(3, label("Hide keyboard")))
    exercise(updates, sent, sent, sent).map { calls =>
      val keys = calls(0).body.hcursor.downField("reply_markup")
      assertEquals(keys.get[Boolean]("one_time_keyboard").toOption, Some(true))
      val rows = keys.downField("keyboard").downArray
      assertEquals(rows.downArray.get[String]("text").toOption, Some("Lunch menu"))
      assertEquals(rows.downArray.get[String]("style").toOption, Some("primary"))
      assertEquals(rows.right.downArray.downField("request_poll").focus, Some(Json.obj()))
      val share = rows.right.right.downArray
      assertEquals(share.get[Boolean]("request_location").toOption, Some(true))
      assertEquals(share.right.get[Boolean]("request_contact").toOption, Some(true))
      val buttons = calls(1).body.hcursor.downField("reply_markup").downField("inline_keyboard").downArray.downArray
      assertEquals(buttons.get[String]("callback_data").toOption, Some("LunchAction:Vote"))
      assertEquals(buttons.right.get[String]("callback_data").toOption, Some("LunchAction:Quiz"))
      assertEquals(calls(2).body.hcursor.downField("reply_markup").get[Boolean]("remove_keyboard").toOption, Some(true))
      assertEquals(calls.last, poll(Some(4), config))
    }
  }

  test("optional requests never quote contact or location data and user-created polls stay untracked") {
    def shared(field: String, data: Json) = source.mapObject(_.remove("text").add(field, data))
    val contact = Json.obj("phone_number" -> "5550123".asJson, "first_name" -> "Alex".asJson)
    val location = Json.obj("latitude" -> 45.123.asJson, "longitude" -> 12.456.asJson)
    val updates = batch(
      update(1, shared("contact", contact)), update(2, shared("location", location)),
      update(3, shared("poll", lunch)), answer(4, Vector(1))
    )
    exercise(updates, sent, sent, sent).map { calls =>
      assertEquals(calls.size, 4)
      assert(calls.take(2).forall(_.body.hcursor.downField("reply_parameters").failed))
      assert(!calls(0).body.noSpaces.contains("5550123"))
      assert(!calls(1).body.noSpaces.contains("45.123"))
      assert(calls(2).body.hcursor.get[String]("text").exists(_.contains("belongs to you")))
      assertEquals(calls.last, poll(Some(5), config))
    }
  }

  test("the typed vote action acknowledges first, then receipts stay in the original chat until closure") {
    val closed = Json.obj("update_id" -> 6.asJson, "poll" -> lunch.deepMerge(Json.obj("is_closed" -> Json.True)))
    val other = sender.deepMerge(Json.obj("id" -> 42.asJson))
    val updates = batch(
      click(1, "LunchAction:Vote"), answer(2, Vector(0, 2)), answer(3, Vector(1), other),
      answer(4, Vector.empty), Json.obj("update_id" -> 5.asJson, "poll" -> lunch),
      closed, answer(7, Vector(1))
    )
    exercise(updates, clicked, sentPoll(lunch), sent, sent, sent).map { calls =>
      assertEquals(calls.map(_.uri.path.renderString.split("/").last),
        Vector("answerCallbackQuery", "sendPoll", "sendMessage", "sendMessage", "sendMessage", "getUpdates"))
      assertEquals(calls(0).body.hcursor.get[String]("text").toOption, Some("Received LunchAction.Vote"))
      val request = calls(1).body.hcursor
      assertEquals(request.get[Boolean]("is_anonymous").toOption, Some(false))
      assertEquals(request.get[Boolean]("allows_multiple_answers").toOption, Some(true))
      assertEquals(request.downField("reply_parameters").get[Int]("message_id").toOption, Some(9))
      assertEquals(calls(2).body.hcursor.get[String]("text").toOption, Some("You selected Pizza, Salad."))
      assertEquals(calls(3).body.hcursor.get[String]("text").toOption, Some("Vote withdrawn."))
      assert(calls(4).body.hcursor.get[String]("text").exists(_.contains("Voting closed")))
      assert(calls.slice(1, 5).forall(_.body.hcursor.get[Long]("chat_id").contains(5000000000L)))
      assertEquals(calls.last, poll(Some(8), config))
    }
  }

  test("the quiz marks both correct choices, shuffles, and routes its Back button") {
    val quiz = lunch.deepMerge(Json.obj("type" -> "quiz".asJson, "is_anonymous" -> Json.True))
    exercise(batch(click(1, "LunchAction:Quiz"), click(2, "LunchAction:Menu")), clicked, sentPoll(quiz), clicked, sent)
      .map { calls =>
        val request = calls(1).body.hcursor
        assertEquals(request.get[String]("type").toOption, Some("quiz"))
        assertEquals(request.get[Vector[Int]]("correct_option_ids").toOption, Some(Vector(0, 2)))
        assertEquals(request.get[Boolean]("shuffle_options").toOption, Some(true))
        val back = request.downField("reply_markup").downField("inline_keyboard").downArray.downArray
        assertEquals(back.get[String]("callback_data").toOption, Some("LunchAction:Menu"))
        assert(calls(3).body.hcursor.downField("reply_markup").downField("inline_keyboard").succeeded)
        assertEquals(calls.last, poll(Some(3), config))
      }
  }

  test("unknown buttons and unavailable source messages get an answer without starting another poll") {
    val gone = Json.obj("date" -> 0.asJson, "message_id" -> 3.asJson, "chat" -> privateChat)
    exercise(batch(click(1, "old"), click(2, "LunchAction:Vote", gone), update(3)), clicked, clicked).map { calls =>
      assertEquals(calls.size, 3)
      assertEquals(calls(0).body.hcursor.get[String]("callback_query_id").toOption, Some("click-1"))
      assertEquals(calls(1).body.hcursor.get[String]("callback_query_id").toOption, Some("click-2"))
      assertEquals(calls.last, poll(Some(4), config))
    }
  }
