package stelegram.api.syntax

import io.circe.jawn.parse
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.api.platform.integrations.webapps.domain.requests.SavePreparedKeyboardButtonRequest
import stelegram.bot.*
import stelegram.types as nt

class KeyboardButtonSuite extends CatsEffectSuite:
  private val label = nt.Text("Pick")
  private val icon = nt.IconCustomEmojiId("42")
  private val users = KeyboardButtonRequestUsers(nt.RequestId(1), maxQuantity = Some(nt.MaxQuantity(2)))
  private val chat = KeyboardButtonRequestChat(nt.RequestId(2), nt.ChatIsChannel(false))
  private val managed = KeyboardButtonRequestManagedBot(nt.RequestId(3))
  private val app = WebAppInfo(nt.Url("https://example.org"))

  test("all eight reply actions encode one flat button with the exact Telegram fields") {
    val buttons = Vector[KeyboardButton](
      KeyboardButton.Text(label), KeyboardButton.RequestUsers(label, users),
      KeyboardButton.RequestChat(label, chat), KeyboardButton.RequestManagedBot(label, managed),
      KeyboardButton.RequestContact(label), KeyboardButton.RequestLocation(label),
      KeyboardButton.RequestPoll(label), KeyboardButton.WebApp(label, app)
    )
    val expected = parse("""[
      {"text":"Pick"},
      {"text":"Pick","request_users":{"request_id":1,"max_quantity":2}},
      {"text":"Pick","request_chat":{"request_id":2,"chat_is_channel":false}},
      {"text":"Pick","request_managed_bot":{"request_id":3}},
      {"text":"Pick","request_contact":true},
      {"text":"Pick","request_location":true},
      {"text":"Pick","request_poll":{}},
      {"text":"Pick","web_app":{"url":"https://example.org"}}
    ]""")
    assertEquals(Right(buttons.asJson.deepDropNullValues), expected)
    val markup = replyKeyboard.row(label, label.requestUsers(users), label.requestChat(chat), label.requestManagedBot(managed))
      .row(label.requestContact, label.requestLocation, label.requestPoll, label.requestWebApp(app))
    assertEquals(markup.build.map(_.keyboard.flatten), Right(buttons))
    buttons.foreach { button =>
      val styled = button.withStyle(KeyboardButton.Style.Success).withIcon(icon)
      assertEquals(styled.text, label)
      assertEquals(styled.style, Some(KeyboardButton.Style.Success))
      assertEquals(styled.iconCustomEmojiId, Some(icon))
      assertEquals(styled.ordinal, button.ordinal)
      val payload = styled.asJson.deepDropNullValues.mapObject(_.remove("style").remove("icon_custom_emoji_id"))
      assertEquals(payload, button.asJson.deepDropNullValues)
    }
  }

  test("any, regular and quiz poll pickers keep the request_poll object") {
    val keys = replyKeyboard.row(KeyboardButton.RequestPoll(label),
      label.requestPoll(KeyboardButtonPollType.Regular), label.requestPoll(KeyboardButtonPollType.Quiz))
    val encoded = keys.build.map(_.asJson.deepDropNullValues)
    assertEquals(encoded.toOption, parse("""{"keyboard":[[
      {"text":"Pick","request_poll":{}},
      {"text":"Pick","request_poll":{"type":"regular"}},
      {"text":"Pick","request_poll":{"type":"quiz"}}
    ]]}""").toOption)
  }

  test("a prepared keyboard button and a concrete case use the same style and icon encoding") {
    val button = KeyboardButton.RequestContact(label, Some(icon), Some(KeyboardButton.Style.Primary))
    val request = SavePreparedKeyboardButtonRequest(nt.UserId(4), button)
    assertEquals(Right(request.asJson.deepDropNullValues), parse("""{
      "user_id":4,"button":{"text":"Pick","request_contact":true,"style":"primary","icon_custom_emoji_id":"42"}
    }"""))
    assertEquals(request.asJson.hcursor.downField("button").focus, Some(button.asJson))
    assertEquals(label.requestContact.withIcon(icon).withStyle(KeyboardButton.Style.Primary), button: KeyboardButton)
    assertEquals(KeyboardButton(label).withStyle(KeyboardButton.Style.Danger).asJson.hcursor.get[String]("style").toOption,
      Some("danger"))
  }

  test("the public cases rule out conflicting actions, untyped styles and arbitrary poll types") {
    assert(typeChecks("KeyboardButton.RequestContact(label)"))
    assert(!typeChecks("KeyboardButton.RequestContact(label, requestLocation = Some(nt.RequestLocation(true)))"))
    assert(!typeChecks("KeyboardButton(label, requestUsers = Some(users), requestChat = Some(chat))"))
    assert(!typeChecks("KeyboardButton.RequestChat(label)"))
    assert(!typeChecks("""label.requestPoll(nt.Type("unknown"))"""))
    assert(!typeChecks("""label.requestContact.withStyle(nt.Style("unknown"))"""))
    assert(!typeChecks("keyboard.row(KeyboardButton.RequestContact(label))"))
  }
