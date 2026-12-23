# Telegram models

Each Bot API type has its own file under `bot/src/main/scala/stelegram/bot`.
Closed unions reference variants across files. TL result types live in
`stelegram.tl.core` or `stelegram.tl.namespaces`, alongside their companions
and constructors. The shared `TlObject` trait is open. Individual TL result traits
remain sealed.

[Layout rules](../tools/layout.mjs) group models and services by domain.
Scala exports keep short imports such as `stelegram.bot.MessageContent`,
`stelegram.tl.messages.*` and `stelegram.api.text.TextService` available.
Scaladoc lists the defining packages.

- `stelegram.bot` models [Bot API 10.5](https://core.telegram.org/bots/api). Scala fields use lowerCamelCase. Circe reads and writes Telegram’s snake_case keys. Integers use `Long`, arrays use `Vector`, optional scalars use `Option`, and fixed tags use singleton types.
- `stelegram.tl` models [client API layer 225](https://core.telegram.org/schema?layer=225). Each result type groups constructors in its companion. Namespaces such as `stelegram.tl.messages` follow TL. Constructor IDs use signed 32-bit integers. A repeated flag becomes one enum with `Absent` and `Present` cases. Independent fields keep their boolean markers or optional values.

- `stelegram.miniapp` models [Telegram Mini Apps](https://core.telegram.org/bots/webapps).
  Models represent WebApp state, parameters, and event payloads. Objects with
  only JavaScript methods are empty records. No JavaScript bridge is required.

## Choosing an alternative

The [optional field audit](option-audit.md) lists the changed constructors and remaining independent fields.
Use named arguments when migrating. A missing required choice now fails at compile time.

```scala
import stelegram.{bot, types as nt}
import stelegram.api.text.domain.requests.SendMessageRequest

val button = bot.InlineKeyboardButton(
  nt.Text("Open"),
  bot.InlineKeyboardButton.Action.CallbackData(nt.CallbackData("open"))
)
val request = SendMessageRequest(
  nt.Text("<b>Welcome</b>"),
  chatId = Some(nt.ChatId(42)),
  topic = bot.DeliveryTopic.Forum(nt.MessageThreadId(3)),
  format = bot.TextFormat.Parsed(nt.ParseMode("HTML")),
  replyMarkup = Some(bot.InlineKeyboardMarkup(Vector(Vector(button))))
)

def handle(query: bot.CallbackQuery): Option[nt.Data] =
  query.payload match
    case bot.CallbackQuery.Payload.Data(value) => Some(value)
    case bot.CallbackQuery.Payload.GameShortName(_) => None
```

The standard HTTP interpreter checks the destination when it sends a completed draft.
The existing `message.reply` and `chat.sendMessage` syntax supplies the chat ID.
Private codecs convert these choices to Telegram's flat keys, including
`callback_data`, `message_thread_id` and `parse_mode`.

## Reply keyboard buttons

The [KeyboardButton case class](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/KeyboardButton.scala)
owns the text, optional custom emoji icon and optional style. The nested
`KeyboardButton.Action` enum represents [Telegram's mutually exclusive actions](https://core.telegram.org/bots/api#keyboardbutton).
Only actions that need extra information carry a value.

```scala
import stelegram.bot.KeyboardButton
import stelegram.bot.KeyboardButton.{Action, Style}
import stelegram.types.Text

val contact = KeyboardButton(Text("Share phone"), Action.RequestContact).withStyle(Style.Primary)
val location = contact.copy(text = Text("Share location"), action = Action.RequestLocation)
```

Both buttons keep the primary style. The location button requests only a location.

| KeyboardButton.Action | Shortcut with `stelegram.api.syntax.*` | Telegram action field |
| --- | --- | --- |
| `Text` | Pass `label` to `replyKeyboard.row` | None |
| `RequestUsers(users)` | `label.requestUsers(users)` | `request_users` |
| `RequestChat(chat)` | `label.requestChat(chat)` | `request_chat` |
| `RequestManagedBot(settings)` | `label.requestManagedBot(settings)` | `request_managed_bot` |
| `RequestContact` | `label.requestContact` | `request_contact` |
| `RequestLocation` | `label.requestLocation` | `request_location` |
| `RequestPoll(kind)` | `label.requestPoll(kind)` | `request_poll` |
| `WebApp(app)` | `label.requestWebApp(app)` | `web_app` |

### Migrating existing buttons

Keep `KeyboardButton(label)`, `KeyboardButton.RequestContact(label)` and
`KeyboardButton.RequestUsers(label, users)` for construction. For named arguments
use `KeyboardButton(text = label, action = Action.RequestUsers(users))`.
The existing `ReplyKey` name aliases `KeyboardButton`.

Match on `button.action` and read shared fields directly from `button`.

```scala
def requestedPoll(button: KeyboardButton) = button.action match
  case Action.RequestPoll(kind) => Some(kind)
  case _ => None
```

Use `KeyboardButtonPollType.AnyPoll`, `.Regular` or `.Quiz` for the
[poll picker](https://core.telegram.org/bots/api#keyboardbuttonpolltype).
`KeyboardButton.RequestPoll(label)` allows either kind and sends
`"request_poll": {}`. Telegram asks the user to create that poll. To send
one owned by the bot, use [the poll builder](../README.md#native-polls-and-quizzes).

The [generator](../tools/keyboard-buttons.mjs) keeps the wire records private.
Circe encodes flat snake_case fields without enum tags. Telegram still checks
chat availability, icon eligibility and bot permissions.

## Message data and operations

Updates, API responses, nested messages and handlers use `MessageContent`.
It holds the message identity, chat, sender, reply context and one
`MessageContent.Data` value. The older `stelegram.bot.Message` name aliases
`MessageContent`.

Use `message.content` for data transformations and keep `message` for
operations such as `reply` or `pin`. The second argument of a command handler
is the trimmed `MessageContent.Data`. It has no message ID or operations.

### Message context

Use the [context enums](../bot/src/main/scala/stelegram/bot/messaging/messages/context/MessageContext.scala)
through `MessageContent`. Circe checks the flat [Message fields](https://core.telegram.org/bots/api#message)
when decoding a message, including nested replies.

| Field | Allowed values |
| --- | --- |
| `identity` | `Regular(id)` or `Ephemeral(id, receiver)`. Ephemeral messages always expose `messageId` zero. A scheduled message may also have ID zero. |
| `source` | [Chat and author](../bot/src/main/scala/stelegram/bot/messaging/messages/context/MessageSource.scala) with chat-specific fields. Tags and user boosts belong to supergroups. Channel posts and anonymous group admins can carry signatures. Effects belong to private chats. Suggested post info belongs to a channel's direct messages chat. |
| `sender` | [Unknown, user or chat](../bot/src/main/scala/stelegram/bot/messaging/messages/context/Sender.scala). `sender.user` returns the actual user author. `from` preserves the compatibility user Telegram can send alongside `sender_chat`. |
| `guest` | Absent, a query with an ID, or a response with a user or chat caller. `guestQueryId` and `guestCaller` are read accessors. |
| `business` | Personal or connected with a connection ID and optional sending bot. |
| `forward` | Original, manually forwarded or automatically forwarded. Both forward cases carry the origin. |
| `topic` | General, thread, forum or direct. Reply syntax passes a thread ID for forum topics and a topic ID for direct messages. |
| `replyTarget` | No reply, a story, a local or external message, or details of an unavailable message. A message reply may refer to a checklist task or a poll option. |
| `flags` | A set of independent `ProtectedContent`, `PaidPost` and `FromOffline` flags. |

Use `source` when constructing or copying a message. The read accessors
`chat`, `from`, `senderChat`, `senderTag`, `senderBoostCount`, `authorSignature`,
`effectId` and `suggestedPostInfo` come from this one value. The four independent
options are `viaBot`, `editDate`, `paidStarCount` and `replyMarkup`.

```scala
import stelegram.{bot, types as nt}
import stelegram.bot.MessageContent.*

def original(chat: bot.Chat, user: bot.User, id: nt.MessageId, date: nt.Date, body: nt.Text): bot.MessageContent =
  bot.MessageContent(Identity.Regular(id), Source.Ordinary(chat, Sender.User(user)), date, content = Text(body))
```

`Conversation.WithRoot` preserves an [implicit thread root](https://github.com/tdlib/telegram-bot-api/blob/d94d4fb96a00377d068ba2e306e0ce782250d0f5/telegram-bot-api/Client.cpp#L20817-L20846)
alongside an external or story reply. Use `message.replyToMessage` for the
local message Telegram included and `message.replyTarget` for the explicit target.

### Content combinations

Use `message.content` to match one of the 81 known [MessageContent cases](../bot/src/main/scala/stelegram/bot/messaging/messages/MessageContent.scala).
`MessageContent.Empty` represents messages with no recognized content and
the argument data of a text command with no arguments. Circe reads the original
flat Telegram JSON and rejects conflicting known payloads. Service events such
as `PinnedMessage` and `NewChatMembers` are content cases too.

The [Bot API server](https://github.com/tdlib/telegram-bot-api/blob/master/telegram-bot-api/Client.cpp#L5162-L5275)
selects one primary content kind for each message. For example, a sticker
has neither top-level text nor a caption. A custom emoji in text appears
in `entities`. A media caption uses `caption` and `captionEntities`.

The [Message reference](https://core.telegram.org/bots/api#message) documents
three compatibility pairs. The server also supplies `document` for an
`animation`, `photo` for a `live_photo`, and `location` for a `venue`. These
fields describe the same content. Sender, reply context and keyboard markup
can accompany the content independently.

| Content case | Allowed caption position | Media spoiler |
| --- | --- | --- |
| `Animation`, `LivePhoto`, `Photo`, `Video` | Above or below | Yes |
| `PaidMedia`, `Widget` | Above or below | No |
| `Audio`, `Document`, `Voice` | Below | No |
| All other cases | No caption | No |

Only `Audio`, `Document`, `LivePhoto`, `Photo` and `Video` accept an `album`
argument. It defaults to `Album.Single`. Use `Album.Grouped(id)` for a member
of a [media group](https://core.telegram.org/bots/api#sendmediagroup).
Read its ID with `message.mediaGroupId`.

Use `MessageContent.Caption.Above` or `MessageContent.Caption.Below` to keep
the caption and its entities together. Removing a command from a caption
preserves the attachment, album membership and any spoiler. If the command has no arguments,
the caption disappears. Create standalone text with `MessageContent.Text(text)`.

## Update decoding

Telegram permits at most one optional field per [Update](https://core.telegram.org/bots/api#update).
`Update(updateId, event)` represents the payload as an `Option[UpdateEvent]`.
Replace `Update(id, message = Some(msg))` with
`Update(id, Some(UpdateEvent.MessageReceived(msg)))`. The corresponding edit
is `UpdateEvent.MessageEdited(msg)`. Other cases use the Telegram field name
in PascalCase, such as `UpdateEvent.CallbackQuery(query)`.

Circe reads Telegram's original top-level fields. Among top-level message
updates, only `guest_message` carries a required `guest_query_id`.
Conflicting known events
and malformed known payloads fail decoding. An update with no known event
retains its ID and decodes to `None` for the event, so polling can advance
past a future event kind. The [update generator](../tools/updates/generate.mjs)
uses the same fields for enum cases, decoders and typed handler constructors.

## Collection defaults

Pass vectors directly for entities, photos and other optional collections.
Missing or null collections decode as `Vector.empty` when absence means no items.
Empty optional arrays are omitted from requests. Required arrays remain required.
For [setMessageReaction](https://core.telegram.org/bots/api#setmessagereaction),
an empty vector explicitly sends `[]` to clear the reaction.

Some collections retain `Option` because absence conveys information.

| Field | Meaning of absence |
| --- | --- |
| [getUpdates.allowedUpdates](https://core.telegram.org/bots/api#getupdates) | Keep the current subscription. `Some(Vector.empty)` resets it to Telegram's default. |
| [WebhookInfo.allowedUpdates](https://core.telegram.org/bots/api#webhookinfo) | Telegram's default subscription applies. |
| [ChatFullInfo.availableReactions](https://core.telegram.org/bots/api#chatfullinfo) | All emoji reactions are allowed. An empty list permits none. |
| [Poll.correctOptionIds](https://core.telegram.org/bots/api#poll) and [sendPoll](https://core.telegram.org/bots/api#sendpoll) | Quiz answers may be unavailable on input and are required when creating a quiz. |
| [InputRichMessage.blocks](https://core.telegram.org/bots/api#inputrichmessage) | Another source such as HTML or Markdown can supply the content. |
| [PopupParams.buttons](https://core.telegram.org/bots/webapps#popupparams) | The Mini App supplies a close button. A supplied list must contain one to three buttons. |

TL fields controlled by [conditional flags](https://core.telegram.org/mtproto/TL-combinators)
retain `Option` so the flag can distinguish an absent vector from a present empty one.

## Mini Apps

```scala
import stelegram.miniapp.*
import stelegram.types

val viewer = WebAppUser(types.UserId(5000000000L), firstName = types.FirstName("Ada"))
val event: MiniAppEvent = MiniAppEvent.InvoiceClosed(types.Url("https://example.org"), "paid")
```

`WebAppInitData` represents parsed fields. It does not authenticate the user.
Validate the raw `initData` on your server before trusting these fields.

## Scalar types

Each newtype has its own Scala file. For example, `UserId.scala` defines
`types.UserId` through `types.platform.identity.users.fields.identifiers.UserIdHolder.UserId`.
Large domains group files by representation and then alphabetically. These
directories leave Scala imports unchanged.

Search Scaladoc for `UserId` to see its opaque type, constructor, `.value`
accessor, codecs and holder object on one page. Construct values explicitly,
including values inside `Option` and `Vector`. Fixed protocol literals keep
their singleton types.

```scala
import stelegram.{bot, tl, types}

val user = bot.User(types.UserId(5000000000L), types.IsBot(false), types.FirstName("Ada"))
val origin: bot.MessageOrigin = bot.MessageOriginUser(date = types.Date(42), senderUser = user)
val peer: tl.Peer = tl.Peer.PeerUser(user.id)
val rawId: Long = user.id.value
```

The generator shares types for matching field names and representations across
the APIs. Bare `id` fields take their enclosing type's name. For example,
`User.id` and `PeerUser.userId` share `UserId`. Fields with the same name but
different representations use a suffix to distinguish additional representations.

The `bot` module provides Circe codecs for types used by the Bot API methods.
The `api` module provides the methods themselves. TL and Mini Apps remain data
models without RPC implementations or cross-field validation.

## Regenerate

Run from the project root using PowerShell and Node.js. The URLs serve live schemas.
Review changes when Telegram releases a new version.

```powershell
New-Item -ItemType Directory -Force target
Invoke-WebRequest https://core.telegram.org/bots/api -OutFile target/api.html
Invoke-WebRequest https://core.telegram.org/bots/api/types.md -OutFile target/types.md
Invoke-WebRequest https://core.telegram.org/schema -OutFile target/schema.html
Invoke-WebRequest https://core.telegram.org/schema/json -OutFile target/tl.json
Invoke-WebRequest https://core.telegram.org/bots/webapps -OutFile target/webapps.html
node tools/generate.mjs
node tools/generate-methods.mjs
node tools/generate.mjs --check
node tools/generate-methods.mjs --check
```

Use `--check` alone after downloading to compare without overwriting sources.
The generator checks the Bot API index against the full reference, including rich message types, and verifies TL constructor IDs against the HTML schema.
The [Mini Apps parser](../mini-app/generate.mjs) reads the object and event tables.
Review its literal unions and event payload definitions when Telegram changes the prose descriptions.

Both generators use [the method schema](../tools/method-schema.mjs).
Run the model generator first to register method scalars in `stelegram.types`.
The method generator reads `target/api.html` and the checked-in Scala models,
checks the service groups against the Available Methods section and includes
`getUpdates` for long polling.

## Service packages

Each service package contains its Tagless Final trait and companion in one file.
Each request and response has its own file. For example, the
[text package](../api/src/main/scala/stelegram/api/messaging/delivery/text/) contains

```text
text/
  TextService.scala
  domain/
    requests/SendMessageRequest.scala
    responses/SendMessageResponse.scala
```

Method parameters and results reuse the same opaque types as the Bot API
models. For example, `disableNotification` takes `Option[types.DisableNotification]`.
Methods that always return `True` on success use the singleton type `true`.

## Wire codecs

Each service delegates to `api.call(request)`. The request companion provides
its Circe encoder and a `BotMethod[Q, A]` given that pairs the request with its
response, `types.BotMethodName` and file attachments. The response companion
provides its decoder. Custom interpreters use `method.name.value` when they
need the wire spelling of a method.

`BotApi.http` encodes the request, omits absent optional fields, and decodes the
response envelope after checking Telegram's `ok` flag.

Model and opaque scalar companions provide their own codecs. Named union
decoders use Telegram's discriminators. A variant re-exports the union's givens
when Scala needs it for implicit lookup. No codec imports are required.

Circe uses the package-private `TelegramMessage` codec to read the header
and content from one JSON object. Decode a full message with
`json.as[MessageContent]` or just the payload with `json.as[MessageContent.Data]`.
The [message generator](../tools/updates/message.mjs) builds the enum and
decoder from the same fields. [Chimney](https://chimney.readthedocs.io/en/stable/supported-transformations/)
combines the header and content. For `ChatFullInfo`, it combines the profile
and settings with `withFallback`. The compiler checks both mappings.

```scala
import io.circe.syntax.*
import stelegram.api.platform.lifecycle.updates.domain.requests.GetUpdatesRequest
import stelegram.types.Timeout

val params = GetUpdatesRequest(timeout = Some(Timeout(30))).asJson.dropNullValues
```
