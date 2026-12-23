package stelegram.api

import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.bot.{MessageContent, MessageEntity}
import stelegram.bot.MessageContent.*
import stelegram.types as nt

class MessageContentSuite extends CatsEffectSuite:
  private val header = Json.obj(
    "message_id" -> 42.asJson, "date" -> 123.asJson,
    "chat" -> Json.obj("id" -> 7.asJson, "type" -> "private".asJson)
  )
  private val file = Json.obj("file_id" -> "f".asJson, "file_unique_id" -> "u".asJson)
  private val image = file.deepMerge(Json.obj("width" -> 20.asJson, "height" -> 30.asJson))
  private val clip = image.deepMerge(Json.obj("duration" -> 5.asJson))
  private val sticker = image.deepMerge(Json.obj(
    "type" -> "regular".asJson, "is_animated" -> Json.False, "is_video" -> Json.False
  ))
  private val location = Json.obj("latitude" -> 48.8.asJson, "longitude" -> 2.3.asJson)
  private val venue = Json.obj("title" -> "Cafe".asJson, "address" -> "Paris".asJson, "location" -> location)
  private val span = Json.obj("type" -> "bold".asJson, "offset" -> 0.asJson, "length" -> 2.asJson)
  private val caption = Json.obj("caption" -> "Hi".asJson, "caption_entities" -> Json.arr(span))
  private val above = Json.obj("show_caption_above_media" -> Json.True)
  private val spoiler = Json.obj("has_media_spoiler" -> Json.True)
  private val photo = Json.obj("photo" -> Json.arr(image))
  private val document = Json.obj("document" -> file)
  private val animation = document.deepMerge(Json.obj("animation" -> clip))
  private val live = photo.deepMerge(Json.obj("live_photo" -> clip))
  private val video = Json.obj("video" -> clip)
  private val audio = Json.obj("audio" -> clip)
  private val voice = Json.obj("voice" -> clip)
  private val widget = Json.obj("widget" -> Json.obj("html" -> "<b>hello</b>".asJson))
  private val paid = Json.obj("paid_media" -> Json.obj("star_count" -> 1.asJson, "paid_media" -> Json.arr()))
  private val media = List(animation, audio, document, live, paid, photo, video, voice, widget)

  private def decode(body: Json) = header.deepMerge(body).as[MessageContent]
  private def read(body: Json): MessageContent = decode(body).fold(e => fail(e.getMessage), identity)

  test("content decodes independently while a Telegram source requires its identity") {
    val payload = Json.obj("text" -> "Hi".asJson)
    val content: MessageContent.Data = Text(nt.Text("Hi"))
    assertEquals(payload.as[MessageContent.Data], Right(content))
    assert(payload.as[MessageContent].isLeft)
    val source = read(payload)
    assertEquals(source.content, content)
    assertEquals(source.messageId, nt.MessageId(42))
    assertEquals(source.chat.id, nt.ChatId(7))
  }

  test("text and sticker are separate primary kinds, with only text carrying entities and previews") {
    val text = Json.obj("text" -> "Hi".asJson, "entities" -> Json.arr(span), "link_preview_options" -> Json.obj())
    val drawing = Json.obj("sticker" -> sticker)
    read(text).content match
      case Text(value, entities, Some(_)) =>
        assertEquals(value, nt.Text("Hi"))
        assertEquals(entities.map(_.kind), Vector(MessageEntity.Kind.Bold))
      case other => fail(s"Wrong text payload $other")
    assert(read(drawing).content.isInstanceOf[Sticker])
    assert(decode(text.deepMerge(drawing)).isLeft)
    assert(decode(drawing.deepMerge(caption)).isLeft)
    assert(decode(drawing.deepMerge(Json.obj("entities" -> Json.arr(span)))).isLeft)
    assert(decode(drawing.deepMerge(Json.obj("link_preview_options" -> Json.obj()))).isLeft)
  }

  test("invalid content combinations cannot be constructed") {
    assert(typeChecks("""def wrap(s: stelegram.bot.Sticker) = MessageContent.Sticker(s)"""))
    assert(!typeChecks("""def wrap(s: stelegram.bot.Sticker) = MessageContent.Sticker(s, caption = None)"""))
    assert(!typeChecks("""def wrap(v: stelegram.bot.Venue) = MessageContent.Venue(v)"""))
    assert(!typeChecks("""def wrap(a: stelegram.bot.Animation) = MessageContent.Animation(a)"""))
    assert(typeChecks("""def wrap(v: stelegram.bot.Voice, c: Caption.Below) = Voice(v, Some(c))"""))
    assert(!typeChecks("""def wrap(v: stelegram.bot.Voice, c: Caption.Above) = Voice(v, Some(c))"""))
    assert(!typeChecks("""def wrap(v: stelegram.bot.Voice) = Voice(v, spoiler = Spoiler.Hidden)"""))
  }

  test("each compatibility pair decodes together and its secondary field also works independently") {
    read(animation).content match
      case Animation(value, doc, None, Spoiler.Visible) => assertEquals(value.fileId, doc.fileId)
      case _ => fail("Missing animation or document")
    read(live).content match
      case LivePhoto(value, sizes, None, Spoiler.Visible, Album.Single) => assertEquals(sizes.head.width, value.width)
      case _ => fail("Missing live photo or sizes")
    read(Json.obj("venue" -> venue, "location" -> location)).content match
      case Venue(value, coordinates) => assertEquals(value.location, coordinates)
      case _ => fail("Missing venue or location")
    assert(read(photo).content.isInstanceOf[Photo])
    assert(read(document).content.isInstanceOf[Document])
    assert(read(Json.obj("location" -> location)).content.isInstanceOf[Location])
    assert(decode(Json.obj("animation" -> clip)).isLeft)
    assert(decode(Json.obj("live_photo" -> clip)).isLeft)
    assert(decode(Json.obj("venue" -> venue)).isLeft)
    assert(decode(animation.deepMerge(photo)).isLeft)
    assert(decode(live.deepMerge(document)).isLeft)
  }

  test("every captionable media kind preserves formatting and only supports its own presentation flags") {
    val movable = Set(animation, live, paid, photo, video, widget)
    val coverable = Set(animation, live, photo, video)
    for body <- media do
      val titled = body.deepMerge(caption)
      val source = read(titled)
      assertEquals(source.caption, Some(nt.Caption("Hi")))
      assertEquals(source.captionEntities.map(_.length.value), Vector(2L))
      assertEquals(decode(titled.deepMerge(above)).isRight, movable(body), body.noSpaces)
      assertEquals(decode(body.deepMerge(spoiler)).isRight, coverable(body), body.noSpaces)
      assertEquals(decode(titled.deepMerge(above).deepMerge(spoiler)).isRight, coverable(body))
      assert(decode(body.deepMerge(above)).isLeft)
      assert(decode(body.deepMerge(Json.obj("caption_entities" -> Json.arr(span)))).isLeft)
    read(photo.deepMerge(caption).deepMerge(above).deepMerge(spoiler)).content match
      case Photo(_, Some(Caption.Above(value, spans)), Spoiler.Hidden, Album.Single) =>
        assertEquals(value, nt.Caption("Hi"))
        assertEquals(spans.size, 1)
      case _ => fail("Missing caption position or spoiler")
  }

  test("album membership belongs to supported media, including live photos") {
    val album = Json.obj("media_group_id" -> "album".asJson)
    val expected = nt.MediaGroupId("album")
    for body <- List(photo, live, video, audio, document) do
      val grouped = body.deepMerge(album)
      val source = read(grouped)
      assertEquals(source.mediaGroupId, Some(expected))
      assertEquals(grouped.as[MessageContent.Data].map(_.mediaGroupId), Right(Some(expected)))
      assertEquals(read(body).mediaGroupId, None)
    for body <- List(voice, widget, paid, animation, Json.obj("text" -> "hi".asJson), Json.obj()) do
      assert(decode(body.deepMerge(album)).isLeft)
      assert(body.deepMerge(album).as[MessageContent.Data].isLeft)
    assert(!typeChecks("""Text(nt.Text("hi"), album = Album.Grouped(nt.MediaGroupId("id")))"""))
    assert(!typeChecks("""def bad(m: MessageContent) = m.copy(mediaGroupId = None)"""))
  }

  test("service events are content, independent of sender, reply data and keyboard") {
    val created = Json.obj("group_chat_created" -> Json.True)
    val renamed = Json.obj("new_chat_title" -> "New title".asJson)
    val context = Json.obj("reply_to_message" -> header, "reply_markup" -> Json.obj("inline_keyboard" -> Json.arr()))
    val source = read(created.deepMerge(context))
    assertEquals(source.content, GroupChatCreated)
    assert(source.replyToMessage.isDefined && source.replyMarkup.isDefined)
    assertEquals(read(renamed).content, NewChatTitle(nt.NewChatTitle("New title")))
    assert(decode(renamed.deepMerge(created)).isLeft)
    assert(decode(created.deepMerge(photo)).isLeft)
    assert(decode(Json.obj("group_chat_created" -> Json.False)).isLeft)
  }

  test("unknown content is tolerated while malformed known fields fail") {
    val future = Json.obj("future_payload" -> Json.obj(), "text" -> Json.Null)
    assertEquals(read(future).content, Empty)
    assertEquals(read(future.deepMerge(Json.obj("text" -> "hi".asJson))).content, Text(nt.Text("hi")))
    assert(decode(Json.obj("sticker" -> Json.obj())).isLeft)
    assert(decode(Json.obj("caption" -> "orphan".asJson)).isLeft)
    assert(decode(Json.obj("text" -> "hi".asJson, "caption" -> "invalid".asJson)).isLeft)
  }
