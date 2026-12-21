# STelegram

Scala 3 library for Telegram bots. Uses Cats Effect, http4s and Circe.

- [api](api/) provides 29 independent Tagless Final services for Telegram’s [Available methods](https://core.telegram.org/bots/api#available-methods) and `getUpdates`.
- [polling](polling/) runs bots with long polling. The [echo example](polling/src/main/scala/stelegram/example/) needs only `UpdatesService` and `TextService`.
- [bot](bot/) and [mini-app](mini-app/) contain generated Bot API, TL and Mini Apps [models](docs/models.md).

## Run the echo bot

Set `TELEGRAM_BOT_TOKEN` in your environment, then run `sbt polling/run`.
Use one polling process per token and disable any existing webhook first.

## Use a service

Each method takes a request case class and returns its response in `F`.
Construct only the services you need from a shared `BotApi.http(client, token)`.

```scala
import stelegram.api.{SendMessageRequest, SendMessageResponse, TextService}
import stelegram.types.{ChatId, Text}

def greet[F[_]](messages: TextService[F], chat: ChatId): F[SendMessageResponse] =
  messages.sendMessage(SendMessageRequest(text = Text("Hello!"), chat_id = Some(chat)))
```

For file uploads, pass `bot.InputFile` directly or use `attach://name` in nested
media and supply the matching file in the request’s `attachments` map.

## Verify

```sh
sbt compile test checkModels
```
