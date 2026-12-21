package stelegram.miniapp

import scala.compiletime.testing.typeChecks
import stelegram.{bot, types}

object MiniAppChecks:
  def main(args: Array[String]): Unit =
    val user = WebAppUser(types.UserId(5000000000L), first_name = types.FirstName("Ada"))
    val init = WebAppInitData(
      user = Some(user),
      chat_type = Some("sender"),
      auth_date = types.AuthDate(123L),
      hash = types.Hash("test"),
      signature = types.SignatureString("test")
    )
    val botUser = bot.User(user.id, types.IsBot(false), user.first_name)
    assert(init.user.exists(_.id == botUser.id))
    assert(!typeChecks("WebAppUser(types.ChatId(1L), first_name = types.FirstName(\"Ada\"))"))
    assert(typeChecks("val status: InvoiceStatus = \"paid\""))
    assert(!typeChecks("val status: InvoiceStatus = \"sent\""))

    val button = PopupButton(id = Some(types.PopupButtonId("ok")), `type` = Some("ok"))
    def pressedId(event: MiniAppEvent): Option[String] = event match
      case MiniAppEvent.PopupClosed(id) => id.map(_.value)
      case _ => None
    assert(pressedId(MiniAppEvent.PopupClosed(button.id)).contains("ok"))
    assert(pressedId(MiniAppEvent.PopupClosed()).isEmpty)
    val point = LocationData(types.Latitude(12.5), types.Longitude(23.5))
    assert(point.altitude.isEmpty && point.latitude.value == 12.5)
    assert(ThemeParams().bg_color.isEmpty)
    assert(MiniAppEvent.Activated != MiniAppEvent.Deactivated)
