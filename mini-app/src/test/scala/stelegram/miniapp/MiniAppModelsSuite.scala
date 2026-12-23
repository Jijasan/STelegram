package stelegram.miniapp

import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types}

class MiniAppModelsSuite extends CatsEffectSuite:
  test("Mini App and Bot API users share typed user identifiers") {
    val user = WebAppUser(types.UserId(5000000000L), firstName = types.FirstName("Ada"))
    val init = WebAppInitData(
      user = Some(user),
      launch = WebAppInitData.Launch.Direct("sender"),
      authDate = types.AuthDate(123L),
      hash = types.Hash("test"),
      signature = types.SignatureString("test")
    )
    val botUser = bot.User(user.id, types.IsBot(false), user.firstName)
    assertEquals(init.user.map(_.id), Some(botUser.id))
    assert(!typeChecks("""WebAppUser(types.ChatId(1L), firstName = types.FirstName("Ada"))"""))
  }

  test("invoice status accepts only supported literals") {
    assert(typeChecks("""val status: InvoiceStatus = "paid" """))
    assert(!typeChecks("""val status: InvoiceStatus = "sent" """))
  }

  test("closing a popup preserves the selected button or dismissal") {
    val button = PopupButton(PopupButton.Kind.Ok, Some(types.PopupButtonId("ok")))
    assertEquals(button.`type`, "ok")
    assert(!typeChecks("PopupButton(PopupButton.Kind.Destructive())"))
    assert(!typeChecks("PopupButton(PopupButton.Kind.Ok(types.Text(\"OK\")))"))
    def pressedId(event: MiniAppEvent): Option[types.PopupButtonId] = event match
      case MiniAppEvent.PopupClosed(id) => id
      case _ => fail("Expected a popup event")

    assertEquals(pressedId(MiniAppEvent.PopupClosed(button.id)), Some(types.PopupButtonId("ok")))
    assertEquals(pressedId(MiniAppEvent.PopupClosed()), None)
  }

  test("location data preserves coordinates without requiring altitude") {
    val point = LocationData(types.Latitude(12.5), types.Longitude(23.5))
    assertEquals(point.latitude.value, 12.5)
    assertEquals(point.longitude.value, 23.5)
    assertEquals(point.altitude, None)
  }

  test("theme background color is optional") {
    assertEquals(ThemeParams().bgColor, None)
  }

  test("activation and deactivation are distinct events") {
    assertNotEquals(MiniAppEvent.Activated, MiniAppEvent.Deactivated)
  }
