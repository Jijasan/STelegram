package stelegram

import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks

class BotModelsSuite extends CatsEffectSuite:
  test("a TL marker and its payload must be present together") {
    import tl.MessageReplies.MessageReplies
    val thread = MessageReplies.CommentThread.Present(types.ChannelId(27))
    val replies = MessageReplies(thread, types.Replies(3), types.RepliesPts(12))
    assertEquals(replies.constructorId, types.ConstructorId(-2083123262))
    assert(!typeChecks("replies.copy(comments = true)"))
    assert(!typeChecks("MessageReplies.CommentThread.Present()"))
  }

  private val userId = types.UserId(5000000000L)
  private val user = bot.User(userId, isBot = types.IsBot(false), firstName = types.FirstName("Ada"))
  private val data: bot.MessageContent.Data = bot.MessageContent.Text(types.Text("hello"))
  private val message: bot.MessageContent = bot.Message(
    bot.MessageContent.Identity.Regular(types.MessageId(7)),
    date = types.Date(42),
    chat = bot.Chat(types.ChatId(3), bot.Chat.Kind.Private()),
    content = data
  )

  test("users preserve large identifiers and default to no username") {
    assertEquals(user.id.value, 5000000000L)
    assertEquals(user.isBot.value, false)
    assertEquals(user.firstName.value, "Ada")
    assertEquals(user.username, None)
  }

  test("message decoders are public while the wire model stays private") {
    assert(typeChecks("summon[io.circe.Decoder[bot.MessageContent]]"))
    assert(typeChecks("summon[io.circe.Decoder[bot.MessageContent.Data]]"))
    assert(!typeChecks("type Wire = bot.TelegramMessage"))
    assert(!typeChecks("type Wire = bot.messaging.messages.TelegramMessage"))
  }

  test("standalone content and source messages remain distinct") {
    assertEquals(data.text, Some(types.Text("hello")))
    assertEquals(message.text, data.text)
    assert(!typeChecks("val dataOnly: bot.MessageContent.Data = message"))
    assert(!typeChecks("val source: bot.MessageContent = data"))
    assert(!typeChecks("bot.UpdateEvent.MessageReceived(data)"))
    assert(!typeChecks("""message.copy(text = Some(types.Text("hello")))"""))
    assert(!typeChecks("""bot.MessageContent.Text(types.Text("hello"), sticker = None)"""))
  }

  test("an update accepts one message event at a time") {
    val received = bot.UpdateEvent.MessageReceived(message)
    val edited = bot.UpdateEvent.MessageEdited(message)
    assertEquals(bot.Update(types.UpdateId(1), Some(received)).event, Some(received))
    assertEquals(bot.Update(types.UpdateId(2), Some(edited)).event, Some(edited))
    assert(!typeChecks("bot.Update(types.UpdateId(1), Some(received), Some(edited))"))
    assert(!typeChecks("bot.Update(types.UpdateId(1), message = Some(message), editedMessage = Some(message))"))
  }

  test("user origins expose their sender through the message origin union") {
    val origin: bot.MessageOrigin = bot.MessageOriginUser(date = types.Date(42), senderUser = user)
    origin match
      case bot.MessageOriginUser("user", _, sender) => assertEquals(sender.id, userId)
      case _ => fail("Expected a user origin")
  }

  test("photos belong to the media, poll and poll option unions") {
    val media: bot.InputMedia & bot.InputPollMedia & bot.InputPollOptionMedia =
      bot.InputMediaPhoto(media = types.Media("file-id"))
    assert(media.isInstanceOf[bot.InputMediaPhoto])
  }

  test("rich text sequences retain nested formatting") {
    val rich: bot.RichText = bot.RichTextBold(text = bot.RichText.Plain(types.Text("hello")))
    assertEquals(bot.RichText.Sequence(Vector(rich)).values, Vector(rich))
  }

  test("TL user peers require a user identifier") {
    assert(typeChecks("tl.Peer.PeerUser(types.UserId(1L))"))
    assert(!typeChecks("tl.Peer.PeerUser(1L)"))
    assert(!typeChecks("tl.Peer.PeerUser(types.ChatId(1L))"))
  }

  test("TL peer variants expose their own identifiers") {
    def peerId(peer: tl.Peer): Long = peer match
      case tl.Peer.PeerUser(id) => id.value
      case tl.Peer.PeerChat(id) => id.value
      case tl.Peer.PeerChannel(id) => id.value

    val peer = tl.Peer.PeerUser(userId)
    assertEquals(peerId(peer), userId.value)
    assertEquals(peerId(tl.Peer.PeerChat(types.ChatId(2))), 2L)
    assertEquals(peerId(tl.Peer.PeerChannel(types.ChannelId(3))), 3L)
    assertEquals(peer.constructorId.value, 1498486562)
    assertEquals(tl.VectorOf.constructorId.value, 0x1cb5c415)
  }

  test("TL photos default to no spoiler or expiry") {
    val photo = tl.InputMedia.InputMediaPhoto(id = tl.InputPhoto.InputPhotoEmpty)
    assertEquals(photo.spoiler.value, false)
    assertEquals(photo.ttlSeconds, None)
  }
