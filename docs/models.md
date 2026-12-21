# Telegram models

Each Bot API type has its own file under `bot/src/main/scala/stelegram/bot`.
Closed unions reference variants across files. Each TL result type lives in
`bot/src/main/scala/stelegram/tl` or its namespace directory, alongside its companion
and constructors. The shared `TlObject` trait is open. Individual TL result traits
remain sealed.

- `stelegram.bot` models [Bot API 10.5](https://core.telegram.org/bots/api). Field names follow Telegram. Integers use `Long`, arrays use `Vector`, optional fields use `Option`, and fixed tags use singleton types.
- `stelegram.tl` models [client API layer 225](https://core.telegram.org/schema?layer=225). Each result type groups constructors in its companion. Namespaces such as `stelegram.tl.messages` follow TL. Constructor IDs use signed 32-bit integers. Flag-only fields use booleans, conditional values use `Option`, and generic vectors use Scala `Vector`.

- `stelegram.miniapp` models [Telegram Mini Apps](https://core.telegram.org/bots/webapps).
  Models represent WebApp state, parameters, and event payloads. Objects with
  only JavaScript methods are empty records. No JavaScript bridge is required.

## Mini Apps

```scala
import stelegram.miniapp.*
import stelegram.types

val viewer = WebAppUser(types.UserId(5000000000L), first_name = types.FirstName("Ada"))
val event: MiniAppEvent = MiniAppEvent.InvoiceClosed(types.Url("https://example.org"), "paid")
```

`WebAppInitData` represents parsed fields. It does not authenticate the user.
Validate the raw `initData` on your server before trusting these fields.

## Scalar types

Each scalar has an opaque type, an `apply` constructor, and a `.value` accessor
in its own holder object. For example, `types.UserId` is shorthand for
`types.UserIdHolder.UserId`. Construct values explicitly, including values
inside `Option` and `Vector`. Fixed protocol literals keep their singleton types.

```scala
import stelegram.{bot, tl, types}

val user = bot.User(types.UserId(5000000000L), types.IsBot(false), types.FirstName("Ada"))
val origin: bot.MessageOrigin = bot.MessageOriginUser(date = types.Date(42), sender_user = user)
val peer: tl.Peer = tl.Peer.PeerUser(user.id)
val rawId: Long = user.id.value
```

The generator shares types for matching field names and representations across
the APIs. Bare `id` fields take their enclosing type's name. For example,
`User.id` and `PeerUser.user_id` share `UserId`. Fields with the same name but
different representations use a suffix to distinguish additional representations.

The generated modules cover data types. RPC methods, wire codecs, and validation
of cross-field constraints such as shared flag bits are outside their scope.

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

The method generator reads `target/api.html` and the checked-in Scala models.
It checks the service groups against the Available Methods section and includes
`getUpdates` for long polling. Run it after regenerating the models.
