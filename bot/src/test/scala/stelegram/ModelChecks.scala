package stelegram

@main def checkModels: Unit =
  import scala.compiletime.testing.typeChecks
  val id = types.UserId(5000000000L)
  val user = bot.User(id, isBot = types.IsBot(false), firstName = types.FirstName("Ada"))
  assert(user.id.value == 5000000000L && !user.isBot.value && user.firstName.value == "Ada")
  assert(!typeChecks("stelegram.tl.Peer.PeerUser(1L)"))
  assert(!typeChecks("stelegram.tl.Peer.PeerUser(stelegram.types.ChatId(1L))"))
  assert(typeChecks("stelegram.tl.Peer.PeerUser(stelegram.types.UserId(1L))"))
  assert(user.username.isEmpty)
  val data: bot.MessageContent.Data = bot.MessageContent.Text(types.Text("hello"))
  assert(!typeChecks("type Wire = bot.TelegramMessage"))
  assert(!typeChecks("type Wire = bot.messaging.messages.TelegramMessage"))
  assert(typeChecks("summon[io.circe.Decoder[bot.MessageContent]]"))
  assert(typeChecks("summon[io.circe.Decoder[bot.MessageContent.Data]]"))
  val message: bot.MessageContent = bot.Message(bot.MessageContent.Identity.Regular(types.MessageId(7)), date = types.Date(42),
    chat = bot.Chat(types.ChatId(3), types.Type("private")), content = data)
  assert(data.text.contains(types.Text("hello")) && message.text == data.text)
  assert(!typeChecks("val dataOnly: bot.MessageContent.Data = message"))
  assert(!typeChecks("val source: bot.MessageContent = data"))
  assert(!typeChecks("bot.UpdateEvent.MessageReceived(data)"))
  assert(!typeChecks("message.copy(text = Some(types.Text(\"hello\")))"))
  assert(!typeChecks("bot.MessageContent.Text(types.Text(\"hello\"), sticker = None)"))
  val received = bot.UpdateEvent.MessageReceived(message)
  val edited = bot.UpdateEvent.MessageEdited(message)
  assert(bot.Update(types.UpdateId(1), Some(received)).event.contains(received))
  assert(!typeChecks("bot.Update(types.UpdateId(1), Some(received), Some(edited))"))
  assert(!typeChecks("bot.Update(types.UpdateId(1), message = Some(message), editedMessage = Some(message))"))
  val origin: bot.MessageOrigin = bot.MessageOriginUser(date = types.Date(42), senderUser = user)
  assert(origin match
    case bot.MessageOriginUser("user", _, sender) => sender.id == id
    case _ => false
  )
  val media: bot.InputMedia & bot.InputPollMedia & bot.InputPollOptionMedia =
    bot.InputMediaPhoto(media = types.Media("file-id"))
  assert(media.isInstanceOf[bot.InputMediaPhoto])
  val rich: bot.RichText = bot.RichTextBold(text = bot.RichText.Plain(types.Text("hello")))
  assert(bot.RichText.Sequence(Vector(rich)).values.head == rich)

  def peerId(peer: tl.Peer): Long = peer match
    case tl.Peer.PeerUser(userId) => userId.value
    case tl.Peer.PeerChat(chatId) => chatId.value
    case tl.Peer.PeerChannel(channelId) => channelId.value

  val peer = tl.Peer.PeerUser(id)
  assert(peerId(peer) == id.value && peer.constructorId.value == 1498486562)
  val photo = tl.InputMedia.InputMediaPhoto(id = tl.InputPhoto.InputPhotoEmpty)
  assert(!photo.spoiler.value && photo.ttlSeconds.isEmpty)
  assert(tl.VectorOf.constructorId.value == 0x1cb5c415)
