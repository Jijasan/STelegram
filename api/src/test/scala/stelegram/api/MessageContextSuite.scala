package stelegram.api

import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.bot.MessageContent.*

class MessageContextSuite extends CatsEffectSuite:
  private val chat = Json.obj("id" -> 7.asJson, "type" -> "supergroup".asJson)
  private val privateChat = "chat" -> Json.obj("id" -> 7.asJson, "type" -> "private".asJson)
  private val channel = "chat" -> Json.obj("id" -> 7.asJson, "type" -> "channel".asJson)
  private val group = "chat" -> Json.obj("id" -> 7.asJson, "type" -> "group".asJson)
  private val directChat = "chat" -> chat.deepMerge(Json.obj("is_direct_messages" -> Json.True))
  private val user = Json.obj("id" -> 9.asJson, "first_name" -> "Sam".asJson, "is_bot" -> Json.True)
  private val origin = Json.obj("type" -> "user".asJson, "sender_user" -> user, "date" -> 3.asJson)
  private val header = Json.obj("message_id" -> 42.asJson, "date" -> 5.asJson, "chat" -> chat)
  private val root = "reply_to_message" -> header.deepMerge(Json.obj("message_id" -> 12.asJson))
  private val thread = "message_thread_id" -> 12.asJson
  private val forum = "is_topic_message" -> Json.True
  private val direct = "direct_messages_topic" -> Json.obj("topic_id" -> 6.asJson)
  private val external = "external_reply" -> Json.obj("origin" -> origin)
  private val story = "reply_to_story" -> Json.obj("chat" -> chat, "id" -> 10.asJson)
  private val quote = "quote" -> Json.obj("text" -> "part".asJson, "position" -> 0.asJson)
  private val task = "reply_to_checklist_task_id" -> 15.asJson
  private val poll = "reply_to_poll_option_id" -> "option".asJson

  private def decode(fields: (String, Json)*) =
    header.deepMerge(Json.obj(fields*)).as[bot.MessageContent]

  private def read(fields: (String, Json)*): bot.MessageContent =
    decode(fields*).fold(e => fail(e.getMessage), identity)

  test("invalid identity, topic, forward and reply combinations are absent from the public model") {
    assert(typeChecks("Identity.Ephemeral(nt.EphemeralMessageId(1))"))
    assert(!typeChecks("Identity.Ephemeral(nt.EphemeralMessageId(1), nt.MessageId(7))"))
    assert(!typeChecks("Identity.Regular(nt.MessageId(1), receiver = None)"))
    assert(!typeChecks("Topic.Forum()"))
    assert(!typeChecks("Business.Connected(senderBot = None)"))
    assert(!typeChecks("Forward.Automatic()"))
    assert(!typeChecks("def bad(s: bot.Story) = ReplyTarget.Story(s, quote = None)"))
    assert(!typeChecks("def bad(m: bot.MessageContent) = Conversation.WithRoot(ThreadKind.Forum, m, ReplyTarget.Local(m))"))
    assert(!typeChecks("ReplyTarget.Specific(ReplyPart.Whole)"))
    assert(!typeChecks("def bad(m: bot.MessageContent) = m.copy(guestBotCallerUser = None)"))
  }

  test("only ephemeral messages carry a receiver, scheduled messages also use ID zero") {
    val zero = "message_id" -> 0.asJson
    val ephemeral = "ephemeral_message_id" -> 22.asJson
    val receiver = "receiver_user" -> user
    assertEquals(read(zero).identity, Identity.Regular(nt.MessageId(0)))
    assertEquals(read(zero, ephemeral).identity, Identity.Ephemeral(nt.EphemeralMessageId(22)))
    val source = read(zero, ephemeral, receiver)
    assertEquals(source.messageId, nt.MessageId(0))
    assertEquals(source.identity, Identity.Ephemeral(nt.EphemeralMessageId(22), user.as[bot.User].toOption))
    assert(decode(ephemeral).isLeft)
    assert(decode(zero, receiver).isLeft)
  }

  test("guest callers are exclusive while a chat sender can include a compatibility user") {
    val byUser = "guest_bot_caller_user" -> user
    val byChat = "guest_bot_caller_chat" -> chat
    val source = read(byUser, "from" -> user, "sender_chat" -> chat)
    assertEquals(source.from, user.as[bot.User].toOption)
    assertEquals(source.guestCaller, GuestCaller.User(user.as[bot.User].fold(e => fail(e.getMessage), identity)))
    assertEquals(source.sender, Sender.Chat(source.chat, source.from))
    assertEquals(source.sender.user, None)
    assertEquals(read(byChat).guestCaller, GuestCaller.Chat(source.chat))
    assert(decode(byUser, byChat).isLeft)
    val query = read("guest_query_id" -> "query".asJson)
    assertEquals(query.guest, Guest.Query(nt.GuestQueryId("query")))
    assertEquals(query.guestQueryId, Some(nt.GuestQueryId("query")))
    assertEquals(read().guest, Guest.Absent)
    assert(decode(byUser, byChat, "guest_query_id" -> "query".asJson).isLeft)
  }

  test("guest query IDs belong to guest message updates") {
    val query = header.deepMerge(Json.obj("guest_query_id" -> "q".asJson))
    def update(key: String, payload: Json) =
      Json.obj("update_id" -> 1.asJson, key -> payload).as[bot.Update]

    assert(update("guest_message", query).isRight)
    assert(update("guest_message", header).isLeft)
    assert(update("message", query).isLeft)
    assert(update("message", header).isRight)
  }

  test("chat-specific fields cannot be attached to a different source using copy") {
    assert(!typeChecks("def bad(m: bot.MessageContent) = m.copy(senderTag = Some(nt.SenderTag(\"x\")))"))
    assert(!typeChecks("def bad(m: bot.MessageContent) = m.copy(chat = m.chat)"))
    assert(!typeChecks("def bad(m: bot.MessageContent) = m.copy(suggestedPostInfo = None)"))
    assert(!typeChecks("def bad(m: bot.MessageContent) = m.copy(from = None, senderChat = None)"))
    assert(!typeChecks("""Source.Supergroup(nt.ChatId(1), bot.Chat.Kind.Private(), Source.Member.Tagged(Sender.Unknown, nt.SenderTag("a")))"""))
    assert(!typeChecks("""def bad(c: bot.Chat) = Source.Member.Boosted(Sender.Chat(c), nt.SenderBoostCount(1))"""))
    assert(!typeChecks("""def bad(i: bot.SuggestedPostInfo) = Source.SuggestedPost(nt.ChatId(1), bot.Chat.Kind.Channel(), Sender.Unknown, i)"""))
  }

  test("only supergroups carry sender tags and user boosts") {
    val author = "from" -> user
    val tag = "sender_tag" -> "maintainer".asJson
    val boosts = "sender_boost_count" -> 3.asJson
    val tagged = read(author, tag)
    assertEquals(tagged.senderTag, Some(nt.SenderTag("maintainer")))
    val boosted = read(author, tag, boosts)
    assertEquals(boosted.sender.user, boosted.from)
    assertEquals(boosted.senderTag, tagged.senderTag)
    assertEquals(boosted.senderBoostCount, Some(nt.SenderBoostCount(3)))
    assertEquals(read(author, boosts).senderTag, None)
    for other <- List(privateChat, channel, group) do
      assert(decode(other, author, tag).isLeft)
      assert(decode(other, author, boosts).isLeft)
    assert(decode(boosts).isLeft)
    assert(decode(author, "sender_chat" -> chat, boosts).isLeft)
    assert(decode("reply_to_message" -> header.deepMerge(Json.obj(privateChat, tag))).isLeft)
  }

  test("channel signatures and anonymous admin titles keep their actual authors") {
    val signature = "author_signature" -> "Editor".asJson
    val signed = read(channel, signature)
    assertEquals(signed.authorSignature, Some(nt.AuthorSignature("Editor")))
    assertEquals(signed.sender, Sender.Unknown)
    val anonymous = read("from" -> user, "sender_chat" -> chat, signature, "sender_tag" -> "admin".asJson)
    assertEquals(anonymous.authorSignature, signed.authorSignature)
    assertEquals(anonymous.senderTag, Some(nt.SenderTag("admin")))
    assertEquals(anonymous.sender.user, None)
    assertEquals(read(group, "sender_chat" -> group._2, signature).authorSignature, signed.authorSignature)
    assert(decode(privateChat, signature).isLeft)
    assert(decode("from" -> user, signature).isLeft)
  }

  test("suggested posts require a channel direct messages chat and effects require a private chat") {
    val info = "suggested_post_info" -> Json.obj("state" -> "pending".asJson)
    val effect = "effect_id" -> "sparkle".asJson
    val post = read(directChat, direct, info)
    assertEquals(post.suggestedPostInfo, Some(bot.SuggestedPostInfo(nt.State("pending"))))
    assertEquals(directChat._2.as[bot.Chat], Right(post.chat))
    assertEquals(read(privateChat, effect).effectId, Some(nt.EffectId("sparkle")))
    assert(decode(info).isLeft)
    assert(decode(direct, info).isLeft)
    assert(decode(channel, info).isLeft)
    assert(decode(privateChat, info).isLeft)
    assert(decode(effect).isLeft)
    assert(decode(directChat, direct, info, effect).isLeft)
  }

  test("independent metadata can accompany the same message") {
    val source = read(privateChat, "via_bot" -> user, "edit_date" -> 8.asJson, "paid_star_count" -> 2.asJson,
      "reply_markup" -> Json.obj("inline_keyboard" -> Json.arr()))
    assertEquals(source.viaBot, user.as[bot.User].toOption)
    assertEquals(source.editDate, Some(nt.EditDate(8)))
    assertEquals(source.paidStarCount, Some(nt.PaidStarCount(2)))
    assertEquals(source.replyMarkup, Some(bot.InlineKeyboardMarkup(Vector.empty)))
  }

  test("business bots and automatic forwards require their parents") {
    val sender = "sender_business_bot" -> user
    val connection = "business_connection_id" -> "biz".asJson
    val automatic = "is_automatic_forward" -> Json.True
    val forwarded = "forward_origin" -> origin
    assert(decode(sender).isLeft)
    assert(decode(automatic).isLeft)
    assertEquals(read(connection).business, Business.Connected(nt.BusinessConnectionId("biz")))
    assertEquals(read(connection, sender).business, Business.Connected(nt.BusinessConnectionId("biz"), user.as[bot.User].toOption))
    assert(read(forwarded).forward.isInstanceOf[Forward.Manual])
    assert(read(forwarded, automatic).forward.isInstanceOf[Forward.Automatic])
  }

  test("ordinary threads, forum topics and direct message topics are distinct") {
    assertEquals(read().topic, Topic.General)
    assertEquals(read(thread).topic, Topic.Thread(nt.MessageThreadId(12)))
    assertEquals(read(thread, forum).topic, Topic.Forum(nt.MessageThreadId(12)))
    assertEquals(read(direct).topic, Topic.Direct(bot.DirectMessagesTopic(nt.TopicId(6))))
    assert(decode(forum).isLeft)
    assert(decode(direct, thread).isLeft)
    assert(decode(direct, forum).isLeft)
  }

  test("an implicit root can accompany an explicit external or story reply") {
    for target <- List(story, external) do
      val source = read(thread, root, target)
      assert(source.conversation.isInstanceOf[Conversation.WithRoot])
      assertEquals(source.topic, Topic.Thread(nt.MessageThreadId(12)))
      assertEquals(source.replyToMessage.map(_.messageId), Some(nt.MessageId(12)))
      assert(decode(root, target).isLeft)
      assert(decode("message_thread_id" -> 8.asJson, root, target).isLeft)
    assert(read(thread, forum, root, external, quote).replyTarget.isInstanceOf[ReplyTarget.External])
    assert(read(story).replyTarget.isInstanceOf[ReplyTarget.Story])
    assert(read(root, quote).replyTarget.isInstanceOf[ReplyTarget.Local])
    for detail <- List(external, task, poll, quote) do assert(decode(story, detail).isLeft)
  }

  test("reply details survive unresolved targets and preserve the selected part") {
    assert(read(quote).replyTarget.isInstanceOf[ReplyTarget.Quoted])
    assertEquals(read(task).replyTarget, ReplyTarget.Specific(ReplyPart.ChecklistTask(nt.ReplyToChecklistTaskId(15))))
    assertEquals(read(poll).replyTarget, ReplyTarget.Specific(ReplyPart.PollOption(nt.ReplyToPollOptionId("option"))))
    assert(decode(task, poll).isLeft)
    assert(decode(root, task, poll).isLeft)
  }

  test("independent flags survive snake_case decoding") {
    val source = read("is_paid_post" -> Json.True, "has_protected_content" -> Json.True, "is_from_offline" -> Json.True)
    assertEquals(source.flags, Set(Flag.PaidPost, Flag.ProtectedContent, Flag.FromOffline))
    assert(decode("is_paid_post" -> Json.False).isLeft)
  }
