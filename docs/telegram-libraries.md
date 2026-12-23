# Which Telegram bot features should STelegram borrow?

Dear STelegram maintainers,

Across seven GitHub bot libraries in Scala, Python, TypeScript and Rust, **all seven** support long polling, webhooks, command handlers and inline buttons with callbacks. **Six** provide sessions or multi-step conversations. **Five** offer dedicated filters for callback payloads.

**Start with typed buttons.** STelegram already has `onCallbackQuery` and `query.answer`. Today a button takes `types.CallbackData`, while a click returns `Option[types.Data]`. A shared codec could connect both sides, following [aiogram’s typed callbacks](https://github.com/aiogram/aiogram/blob/5071b9ba0c982d369ef000334b7c51434c8475b6/docs/dispatcher/filters/callback_data.rst#L70-L97) and [grammY’s keyboard rows](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/convenience/keyboard.ts#L745-L810).

With the proposed syntax, changing a button label would leave its action intact.

```scala
enum Vote:
  case Yes, No

val choices = keyboard.row(Text("Yes").callback(Vote.Yes), Text("No").callback(Vote.No))
val votes = UpdateHandler.onCallbackQuery.decode[Vote]

def handleVotes[F[_]: {Monad, QueriesService}](save: Vote => F[Unit]): UpdateHandler[F] =
  votes[F] { case (query, vote) => query.answer[F] *> save(vote) }
```

Send the keyboard with `message.reply(tg"Continue?", choices)`. Check [Telegram’s 1–64 byte limit](https://core.telegram.org/bots/api#inlinekeyboardbutton) when building buttons. Let unrelated payloads fall through to the next handler. A failed save should still propagate.

Two smaller shortcuts would fit existing selectors. [Telegraf’s text matching](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/README.md#L53-L62) suggests `incoming.hears(Text("ping"))`. [bot4s command aliases](https://github.com/bot4s/telegram/blob/fe1ac57f841890480b49ca567b6193fbaefc894c/README.md#L145-L165) suggest `incoming.command[F](Command("help") | Command("h"))(showHelp)`.

<details>
<summary>Evidence from seven GitHub repositories</summary>

Counts cover these repositories only. Each feature counts once per library. The state column counts library support, excluding example-only storage. Callback filters count helpers that match payloads before the handler runs.

| Library | Commands and delivery | Inline buttons and callback selection | State across updates |
| --- | --- | --- | --- |
| Canoe · Scala | [Commands and both transports](https://github.com/augustjune/canoe/blob/8d182857ad5868d9ee5064b494fc33338137547f/README.md#L43-L86) | [Handler reads the payload](https://github.com/augustjune/canoe/blob/8d182857ad5868d9ee5064b494fc33338137547f/examples/src/main/scala/samples/CallbackHandling.scala#L32-L53) | [Scenarios](https://github.com/augustjune/canoe/blob/8d182857ad5868d9ee5064b494fc33338137547f/README.md#L30-L65) |
| bot4s · Scala | [Commands](https://github.com/bot4s/telegram/blob/fe1ac57f841890480b49ca567b6193fbaefc894c/README.md#L145-L165), [both transports](https://github.com/bot4s/telegram/blob/fe1ac57f841890480b49ca567b6193fbaefc894c/README.md#L268-L276) | [Tagged callbacks](https://github.com/bot4s/telegram/blob/fe1ac57f841890480b49ca567b6193fbaefc894c/examples/src/CallbacksBot.scala#L23-L43) | [Example defines its own storage](https://github.com/bot4s/telegram/blob/fe1ac57f841890480b49ca567b6193fbaefc894c/examples/src/StatefulBot.scala#L9-L42) |
| aiogram · Python | [Commands and polling](https://github.com/aiogram/aiogram/blob/5071b9ba0c982d369ef000334b7c51434c8475b6/examples/finite_state_machine.py#L31-L136), [webhooks](https://github.com/aiogram/aiogram/blob/5071b9ba0c982d369ef000334b7c51434c8475b6/examples/echo_bot_webhook.py#L71-L98) | [Typed filters](https://github.com/aiogram/aiogram/blob/5071b9ba0c982d369ef000334b7c51434c8475b6/docs/dispatcher/filters/callback_data.rst#L20-L62) | [Finite state machine](https://github.com/aiogram/aiogram/blob/5071b9ba0c982d369ef000334b7c51434c8475b6/examples/finite_state_machine.py#L25-L62) |
| python-telegram-bot · Python | [Commands](https://github.com/python-telegram-bot/python-telegram-bot/blob/b829721b2ba51ed94f54cc42197a6d2c3298302e/examples/inlinekeyboard2.py#L177-L182), [both transports](https://github.com/python-telegram-bot/python-telegram-bot/blob/b829721b2ba51ed94f54cc42197a6d2c3298302e/README.rst#L86-L90) | [Buttons](https://github.com/python-telegram-bot/python-telegram-bot/blob/b829721b2ba51ed94f54cc42197a6d2c3298302e/examples/inlinekeyboard2.py#L53-L73), [pattern matching](https://github.com/python-telegram-bot/python-telegram-bot/blob/b829721b2ba51ed94f54cc42197a6d2c3298302e/examples/inlinekeyboard2.py#L172-L190) | [ConversationHandler](https://github.com/python-telegram-bot/python-telegram-bot/blob/b829721b2ba51ed94f54cc42197a6d2c3298302e/examples/inlinekeyboard2.py#L177-L190) |
| grammY · TypeScript | [Commands](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/composer.ts#L332-L389), [polling](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/bot.ts#L397-L414), [webhooks](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/convenience/webhook.ts#L106-L137) | [Payload triggers](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/composer.ts#L477-L507) | [Sessions](https://github.com/grammyjs/grammY/blob/7289258184855e5fcd33615a95cae1712b2388d0/src/convenience/session.ts#L183-L199) |
| Telegraf · TypeScript | [Commands](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/src/composer.ts#L135-L145), [both transports](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/src/telegraf.ts#L303-L330) | [Buttons](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/src/button.ts#L116-L122), [action triggers](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/src/composer.ts#L763-L774) | [Wizard scenes](https://github.com/telegraf/telegraf/blob/4fb0a27b994cdc8e01148c333d772e7c1ced0631/src/scenes/wizard/index.ts#L8-L46) |
| teloxide · Rust | [Commands and both transports](https://github.com/teloxide/teloxide/blob/85a3a62bcd5c893d20ded768f6a0e0205e16f6d9/README.md#L33-L41) | [Handler reads the payload](https://github.com/teloxide/teloxide/blob/85a3a62bcd5c893d20ded768f6a0e0205e16f6d9/crates/teloxide/examples/purchase.rs#L110-L138) | [Dialogues](https://github.com/teloxide/teloxide/blob/85a3a62bcd5c893d20ded768f6a0e0205e16f6d9/crates/teloxide/examples/purchase.rs#L65-L89) |

</details>
