package stelegram

@main def checkModels(): Unit =
  import scala.compiletime.testing.typeChecks
  val id = types.UserId(5000000000L)
  val user = bot.User(id, is_bot = types.IsBot(false), first_name = types.FirstName("Ada"))
  assert(user.id.value == 5000000000L && !user.is_bot.value && user.first_name.value == "Ada")
  assert(!typeChecks("stelegram.tl.Peer.PeerUser(1L)"))
  assert(!typeChecks("stelegram.tl.Peer.PeerUser(stelegram.types.ChatId(1L))"))
  assert(typeChecks("stelegram.tl.Peer.PeerUser(stelegram.types.UserId(1L))"))
  assert(user.username.isEmpty)
  val origin: bot.MessageOrigin = bot.MessageOriginUser(date = types.Date(42), sender_user = user)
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
  assert(!photo.spoiler.value && photo.ttl_seconds.isEmpty)
  assert(tl.VectorOf.constructorId.value == 0x1cb5c415)
