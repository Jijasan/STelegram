package stelegram.api

import io.circe.{Decoder, Json}
import io.circe.jawn.parse
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.api.gifts.domain.requests.SendGiftRequest
import stelegram.api.interactive.domain.requests.SendPollRequest
import stelegram.api.invites.domain.requests.CreateChatInviteLinkRequest
import stelegram.api.text.domain.requests.SendMessageRequest

class OptionConstraintsSuite extends CatsEffectSuite:
  private def json(s: String): Json = parse(s).fold(e => fail(e.message), identity)

  private def accepted[A: Decoder](value: Json): A =
    value.as[A].fold(e => fail(e.getMessage), identity)

  test("inline buttons must have exactly one action and keep flat Telegram keys") {
    val base = json("""{"text":"Open"}""")
    val valid = base.deepMerge(json("""{"callback_data":"open","style":"primary"}"""))
    val button = accepted[bot.InlineKeyboardButton](valid)
    assertEquals(button.action, bot.InlineKeyboardButton.Action.CallbackData(nt.CallbackData("open")))
    assertEquals(button.asJson.deepDropNullValues, valid)
    assert(base.as[bot.InlineKeyboardButton].isLeft)
    assert(valid.deepMerge(json("""{"url":"https://example.org"}""")).as[bot.InlineKeyboardButton].isLeft)
    assert(!typeChecks("""bot.InlineKeyboardButton(nt.Text("Open"))"""))
  }

  test("callbacks require one message origin and one payload") {
    val base = json("""{"id":"q","from":{"id":7,"first_name":"Ada","is_bot":false},"chat_instance":"c"}""")
    val inline = base.deepMerge(json("""{"inline_message_id":"i"}"""))
    val game = inline.deepMerge(json("""{"game_short_name":"chess"}"""))
    assertEquals(accepted[bot.CallbackQuery](game).payload, bot.CallbackQuery.Payload.GameShortName(nt.GameShortName("chess")))
    assert(inline.as[bot.CallbackQuery].isLeft)
    assert(game.deepMerge(json("""{"data":"other"}""")).as[bot.CallbackQuery].isLeft)
    assert(base.deepMerge(json("""{"data":"open"}""")).as[bot.CallbackQuery].isLeft)
  }

  test("typed entity payloads reject missing or unrelated fields and preserve snake_case") {
    val date = json("""{"type":"date_time","offset":0,"length":3,"unix_time":123,"date_time_format":"d"}""")
    val value = accepted[bot.MessageEntity](date)
    assertEquals(value.kind, bot.MessageEntity.Kind.DateTime(nt.UnixTime(123), Some(nt.DateTimeFormat("d"))))
    assertEquals(value.asJson.deepDropNullValues, date)
    assert(date.deepMerge(json("""{"type":"bold"}""")).as[bot.MessageEntity].isLeft)
    assert(json("""{"type":"text_link","offset":1,"length":3}""").as[bot.MessageEntity].isLeft)
  }

  test("poll media keeps empty objects and rejects simultaneous variants") {
    val location = json("""{"location":{"longitude":1.0,"latitude":2.0}}""")
    assertEquals(accepted[bot.PollMedia](Json.obj()).content, bot.PollMedia.Content.Empty)
    assertEquals(accepted[bot.PollMedia](json("""{"photo":[]}""")).content, bot.PollMedia.Content.Photo(Vector.empty))
    assert(location.as[bot.PollMedia].isRight)
    assert(location.deepMerge(json("""{"photo":[]}""")).as[bot.PollMedia].isLeft)
  }

  test("external replies keep compatible pairs and permit chat without message id") {
    val base = json("""{"origin":{"type":"hidden_user","date":17,"sender_user_name":"Ada"}}""")
    val from = base.deepMerge(json("""{"chat":{"id":123,"type":"channel"}}"""))
    val reply = accepted[bot.ExternalReplyInfo](from)
    assertEquals(reply.source, bot.ExternalReplyInfo.Source.Known(bot.Chat(nt.ChatId(123), bot.Chat.Kind.Channel())))
    assert(base.deepMerge(json("""{"message_id":1}""")).as[bot.ExternalReplyInfo].isLeft)
    val venue = json("""{"venue":{"title":"Park","address":"One","location":{"longitude":1.0,"latitude":2.0}},
                          "location":{"longitude":1.0,"latitude":2.0}}""")
    assert(from.deepMerge(venue).as[bot.ExternalReplyInfo].isRight)
    assert(from.deepMerge(venue).deepMerge(json("""{"photo":[]}""")).as[bot.ExternalReplyInfo].isLeft)
  }

  test("wallet credentials are all or nothing") {
    val wallet = json("""{"address":"a","amount":"0"}""")
    val key = json("""{"public_key":"abc"}""")
    val state = json("""{"state_init":"init"}""")
    assert(wallet.as[bot.WidgetQueryWallet].isRight)
    assert(wallet.deepMerge(key).as[bot.WidgetQueryWallet].isLeft)
    assert(wallet.deepMerge(state).as[bot.WidgetQueryWallet].isLeft)
    assert(wallet.deepMerge(key).deepMerge(state).as[bot.WidgetQueryWallet].isRight)
  }

  test("a payment button uses a constant true marker") {
    val pay = bot.InlineKeyboardButton(nt.Text("Pay"), bot.InlineKeyboardButton.Action.Pay)
    assertEquals(pay.asJson.deepDropNullValues, json("""{"text":"Pay","pay":true}"""))
    assertEquals(accepted[bot.InlineKeyboardButton](pay.asJson.deepDropNullValues), pay)
    assert(json("""{"text":"Pay","pay":false}""").as[bot.InlineKeyboardButton].isLeft)
  }

  test("live location details and limited gift counts cannot be detached from their parents") {
    val point = json("""{"latitude":1.0,"longitude":2.0,"heading":12}""")
    assert(point.as[bot.Location].isLeft)
    assert(point.deepMerge(json("""{"live_period":60}""")).as[bot.Location].isRight)
    val gift = json("""{"id":"g","star_count":5,"sticker":{"file_id":"s","file_unique_id":"u",
      "type":"regular","width":1,"height":1,"is_animated":false,"is_video":false},"total_count":8}""")
    assert(gift.as[bot.Gift].isLeft)
    val limited = accepted[bot.Gift](gift.deepMerge(json("""{"remaining_count":0}""")))
    assertEquals(limited.supply, bot.Gift.Supply.Limited(nt.TotalCount(8), nt.RemainingCount(0)))
  }

  test("profile fields are scoped to chat kind") {
    assert(json("""{"id":7,"type":"channel","first_name":"Ada"}""").as[bot.Chat].isLeft)
    assert(json("""{"id":7,"type":"supergroup","is_forum":true}""").as[bot.Chat].isRight)
    assert(json("""{"id":7,"type":"private","is_forum":true}""").as[bot.Chat].isLeft)
  }

  test("format and topic alternatives use only their own wire fields") {
    val request = SendMessageRequest(nt.Text("hello"), topic = bot.DeliveryTopic.Direct(nt.TopicId(5)),
      format = bot.TextFormat.Parsed(nt.ParseMode("HTML")))
    assertEquals(request.asJson.deepDropNullValues, json("""{"text":"hello","parse_mode":"HTML","direct_messages_topic_id":5}"""))
    assert(!typeChecks("""request.copy(entities = Vector.empty)"""))
    assert(!typeChecks("""request.copy(messageThreadId = Some(nt.MessageThreadId(1)))"""))
  }

  test("quiz fields and relative or absolute deadlines stay separate") {
    val quiz = SendPollRequest.Kind.Quiz(Vector(nt.CorrectOptionIds(0)))
    val poll = SendPollRequest(nt.ChatId(3), nt.Question("Q"), Vector(bot.InputPollOption(nt.Text("A"))),
      kind = quiz, deadline = SendPollRequest.Deadline.At(nt.CloseDate(123)))
    assertEquals(poll.asJson.deepDropNullValues, json("""{"chat_id":3,"question":"Q","options":[{"text":"A"}],
      "type":"quiz","correct_option_ids":[0],"close_date":123}"""))
    assert(!typeChecks("""SendPollRequest.Kind.Quiz()"""))
    assert(!typeChecks("""poll.copy(openPeriod = Some(nt.OpenPeriod(10)))"""))
  }

  test("gift recipients, invite approval and rich content select one representation") {
    val gift = SendGiftRequest(nt.GiftId("gift"), SendGiftRequest.Recipient.User(nt.UserId(4)))
    assertEquals(gift.asJson.deepDropNullValues, json("""{"gift_id":"gift","user_id":4}"""))
    val link = CreateChatInviteLinkRequest(nt.ChatId(7), admission = CreateChatInviteLinkRequest.Admission.Approval)
    assertEquals(link.asJson.deepDropNullValues, json("""{"chat_id":7,"creates_join_request":true}"""))
    val message = bot.InputRichMessage(bot.InputRichMessage.Content.Blocks(Vector.empty))
    assertEquals(message.asJson.deepDropNullValues, json("""{"blocks":[]}"""))
    assert(!typeChecks("""gift.copy(chatId = Some(nt.ChatId(3)))"""))
  }
