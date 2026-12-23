# STelegram

Scala 3 library for Telegram bots. Uses Cats Effect, http4s and Circe.

- [api](api/) provides 29 independent Tagless Final services for Telegram’s [Available methods](https://core.telegram.org/bots/api#available-methods) and `getUpdates`.
- [polling](polling/) runs bots with long polling. The [echo example](polling/src/main/scala/stelegram/example/) uses `SessionService`, `UpdatesService` and `TextService`.
- [bot](bot/) and [mini-app](mini-app/) contain generated Bot API, TL and Mini Apps [models](docs/models.md).

## Run the echo bot

Set `TELEGRAM_BOT_TOKEN` in your environment, then run `sbt polling/run`.
Use one polling process per token and disable any existing webhook first.
Send plain text for a direct echo. Use `/echo` with formatted text or a media
caption to echo just the arguments and preserve formatting.

## Bot identity and handlers

`HandlerBot[F]` fetches `getMe` once before polling and shares the result via
`BotF[F][A]`, an alias for Cats `ReaderT[F, BotInfo, A]`. Import `cats.mtl.Ask`
and use `Ask.ask[BotF[IO], BotInfo]` to read the profile without another API call.
For a single field, use `Ask[BotF[IO], BotInfo].reader(_.username)`.

### First match wins

Combine handlers with `orElse`, Cats `|+|` or `UpdateHandler.first`. Each tries
handlers left to right. A mismatched event, command, target username or filter
passes the update to the next handler. A successful action, even `IO.unit`,
ends routing. An action error stops polling and leaves the failed update unconfirmed.

```scala
import cats.effect.IO
import cats.syntax.all.*
import stelegram.api.syntax.*
import stelegram.api.text.TextService
import stelegram.bot.{MessageContent, Update}
import stelegram.polling.UpdateHandler
import stelegram.types.Command

def routes(start: MessageContent => IO[Unit], rest: Update => IO[Unit])(using TextService[IO]) =
  def echo(source: MessageContent, content: MessageContent.Data): IO[Unit] =
    content.text.traverse_(text => source.reply[IO](text))

  val incoming = UpdateHandler.onMessage | UpdateHandler.onBusinessMessage
  val welcome = incoming.command[IO](Command("start"))(start)
  val repeat = incoming.command[IO](Command("echo"))(echo)
  val plain = incoming.noCommand[IO](message => echo(message, message.content))
  welcome |+| repeat |+| plain |+| UpdateHandler.default[IO](rest)
```

The example accepts both ordinary and business messages. `/start` goes to
`welcome`, `/echo hello` echoes `hello`, text without a command goes to `plain`,
and `/unknown` reaches `rest`. The final `default` accepts **any** remaining
update, including empty updates. Omit it to leave unmatched updates unhandled.

### Command arguments

Both `command` and `botCommand` accept two callback forms.

- `message => ...` receives the original `MessageContent`, even when arguments follow the command.
- `(original, args) => ...` receives the original `MessageContent` and a
  `MessageContent.Data` value. Match directly on `args`. For `/echo@MyBot  hi`,
  `args` is `MessageContent.Text(Text("hi"))`. A bare text command yields
  `MessageContent.Empty`. Caption commands keep their attachment, with
  formatting offsets adjusted to the remaining caption.

Use `original.reply(...)` to respond. The source holds the message ID, chat,
sender and reply context. Only `MessageContent` supports replying, forwarding,
copying to a chat, pinning and reactions. Existing `Message` imports alias
`MessageContent`.

`UpdateHandler.command[IO]`, `botCommand[IO]` and `noCommand[IO]` use new
ordinary messages by default. Call the same methods on a combined selector
to include other kinds. Routing checks the leading `bot_command` entity in
text or captions. In `/echo /help`, the argument to `echo` is `/help`.
`botCommand` accepts bare commands and commands addressed to any of the bot's
active usernames. `command` accepts an optional fixed username.
`noCommand` declines unknown commands and commands addressed to other bots.

### Message content

Handlers, updates and API results use `MessageContent`. Construct a source with
`MessageContent.Identity.Regular(id)` or `MessageContent.Identity.Ephemeral(id, receiver)`.
Use `message.topic`, `message.replyTarget`, `message.guestCaller`, `message.business`
and `message.forward` to match the [message context](docs/models.md#message-context).

The `content` field
holds the `MessageContent.Data` enum. Replace old named arguments such as
`text = Some(text), entities = spans` with `content = MessageContent.Text(text, spans)`.
Read `.text`, `.entities`, `.caption` and `.captionEntities` directly or match on
the [content enum](docs/models.md#content-combinations).

```scala
import stelegram.bot.MessageContent
import stelegram.types.Text

def body(content: MessageContent.Data): Option[Text] = content match
  case MessageContent.Text(value, _, _) => Some(value)
  case media: MessageContent.Captioned => media.caption.map(c => Text(c.text.value))
  case _ => None
```

### Filters and custom handlers

The [echo bot](polling/src/main/scala/stelegram/example/EchoHandler.scala) uses
`stelegram.polling.syntax.*` to apply `ignoreSelf` to the whole chain.
Use `handler.onlyFrom(userId)` to accept one sender or
`handler.exceptFrom(userId)` to exclude them. Updates without a sender pass
through `exceptFrom` and `ignoreSelf`. The latter requires `Ask[F, BotInfo]`.

Use `handler.filter(_.event.isDefined)` for a custom predicate.
`handler.run(update)` returns Cats `OptionT[F, Unit]`. A custom handler can
return `OptionT.none` to decline or `OptionT.liftF(action)` to accept.
`handler.map((update, run) => ...)` wraps that deferred result.
`handler.handle(update)` discards the decision at the polling boundary.

To migrate a plain `Update => F[Unit]` callback, wrap it in
`UpdateHandler.default[F]`. For the previous non-command behavior use
`UpdateHandler.noCommand[F]` with a `MessageContent => F[Unit]` callback.

## Handle updates by event

`Update` carries an `updateId` and an `event: Option[UpdateEvent]`.
Each event kind has an `EventSelector[A]` such as `onMessage`, `onEditedMessage`
or `onCallbackQuery`. The callback receives the payload directly. Use `filter`
to check payloads, `map` to extract values and `|` to take the first match.
Combining different payload types produces a Scala union type.
Use `on` with a partial function to handle several kinds together.

```scala
import cats.effect.IO
import stelegram.bot.{MessageContent, UpdateEvent, User}
import stelegram.polling.UpdateHandler

def newMessages(save: MessageContent => IO[Unit]): UpdateHandler[IO] =
  UpdateHandler.onMessage[IO](save)

def posts(save: MessageContent => IO[Unit]): UpdateHandler[IO] =
  val selected = UpdateHandler.onChannelPost | UpdateHandler.onEditedChannelPost
  selected[IO](save)

def queryAuthors(save: User => IO[Unit]): UpdateHandler[IO] =
  val authors = UpdateHandler.onCallbackQuery.map(_.from) | UpdateHandler.onInlineQuery.map(_.from)
  authors.filter(user => !user.isBot.value)[IO](save)

def anyMessage(save: MessageContent => IO[Unit]): UpdateHandler[IO] =
  UpdateHandler.on[IO] {
    case e: UpdateEvent.WithMessage => save(e.message)
  }
```

The `WithMessage` pattern covers all seven message-bearing kinds. Selecting
the same kind twice with `|` still runs the callback once. Event handlers
decline unmatched and empty updates.
The [generated constructors](polling/src/main/scala/stelegram/polling/EventHandlers.scala)
cover all 29 event kinds. See [update decoding](docs/models.md#update-decoding)
for the wire format and migration from individual optional fields.

## Reply to a message

Import `stelegram.api.syntax.*` and provide the service each operation uses.
The [echo handler](polling/src/main/scala/stelegram/example/EchoHandler.scala)
requires `TextService` through a context bound. `HandlerBot` supplies the underlying API.

```scala
import stelegram.api.syntax.*
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.messaging.delivery.text.domain.responses.SendMessageResponse
import stelegram.bot.MessageContent
import stelegram.types.Text

def greet[F[_]: TextService](message: MessageContent): F[SendMessageResponse] =
  message.reply(Text("Hello!"))
```

`reply` accepts `types.Text`, `FormattedText` or a `SendMessageRequest` with options
such as formatting or a keyboard. It takes the chat, topic, business connection
and [reply target](https://core.telegram.org/bots/api#replyparameters) from the
original message. The echo bot now sends linked replies.

| Syntax | Required service |
| --- | --- |
| `message.reply(Text("Hi"))`, `chat.sendMessage(Text("Hi"))` | `TextService` |
| `message.forwardTo(chat.id)`, `message.copyTo(chat.id)` | `ForwardingService` |
| `message.react(Emoji("👍"))`, `message.clearReaction`, `chat.typing` | `ChatActionsService` |
| `message.pin`, `message.unpin` | `PinnedMessagesService` |
| `query.answer`, `query.answer(Text("Done"))` | `QueriesService` |

## Format messages

With `stelegram.api.syntax.*` imported, interpolate plain `Text` or formatted
fragments. The result carries [Telegram entities](https://core.telegram.org/bots/api#messageentity)
with UTF-16 offsets. User text stays literal, including Markdown punctuation.

```scala
import stelegram.api.syntax.*
import stelegram.types.{Text, Url}

val hello = tg"Hello, " + bold"World!"
val name = Text("Ada 🌍")
val docs = Text("Telegram").link(Url("https://core.telegram.org/bots/api"))
val greeting = tg"Hello " + bold"$name" + tg"! Read $docs."
message.reply(greeting)
```

Use `chat.sendMessage(greeting)` for a standalone message or `greeting.toRequest`
to add options. Fragments combine with Cats `|+|` and can be interpolated again.
Other styles include `italic`, `underline`, `strikethrough`, `spoiler`, `code`,
`pre`, `blockquote`, `expandableBlockquote`, `mention`, `customEmoji` and `dateTime`.

## Use a service

Each method takes a request case class and returns its response in `F`.
Scala fields use lowerCamelCase. Circe maps them to Telegram’s snake_case JSON keys.
All 29 services have summoners. A `given BotApi[F]` supplies their live
implementations. You can also provide individual services directly, e.g. in tests.

```scala
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.api.messaging.delivery.text.domain.responses.SendMessageResponse
import stelegram.types.{ChatId, DisableNotification, Text}

def greet[F[_]: TextService](chat: ChatId): F[SendMessageResponse] =
  TextService[F].sendMessage(SendMessageRequest(
    text = Text("Hello!"),
    chatId = Some(chat),
    disableNotification = Some(DisableNotification(true))
  ))
```

For media, pass `bot.InputFile` for direct uploads or `types.Media` for file IDs
and URLs. For nested uploads, pair `types.Media("attach://photo")` with
`attachments = Map(types.AttachmentName("photo") -> file)`.

## API documentation

Run `sbt doc` from the project root with Node.js on PATH. The searchable site
in `target/scaladoc` combines all four modules. Each class or trait shares a
page with its companion object. Each newtype has a page under its public name
with its holder, constructor, accessor and available codecs. Search results
link to individual members.
The shared navigation menu loads over HTTP.
To preview it with JDK 21, run these commands from the project root.

```sh
cd target/scaladoc
jwebserver -b 127.0.0.1 -p 8127
```

Open [STelegram Scaladoc](http://127.0.0.1:8127/). Model pages link to the
corresponding Telegram definitions. Press Ctrl+C to stop the server.
See [collection defaults](docs/models.md#collection-defaults) for fields where
omitting a list differs from sending an empty one.

## Design notes

[Seven Telegram bot libraries compared](docs/telegram-libraries.md) covers common features and proposed Scala syntax for typed callbacks, text matching and command aliases.

## Verify

Run `sbt test` for all MUnit suites across the four modules. Run `sbt checkModels`
to select just the Bot API, TL and Mini App model tests. All suites extend
`munit.CatsEffectSuite` and can return `IO` directly from a test.

Full repository check

```sh
sbt compile test checkModels
```
