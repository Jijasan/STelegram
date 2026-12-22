package stelegram.api

import io.circe.Json
import io.circe.syntax.*
import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.{bot, types as nt}
import stelegram.bot.MessageContent.*

class MessageContextSuite extends CatsEffectSuite:
  private val chat = Json.obj("id" -> 7.asJson, "type" -> "supergroup".asJson)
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
    assertEquals(source.guestCaller, GuestCaller.User(source.from.get))
    assertEquals(read(byChat).guestCaller, GuestCaller.Chat(source.senderChat.get))
    assert(decode(byUser, byChat).isLeft)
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
