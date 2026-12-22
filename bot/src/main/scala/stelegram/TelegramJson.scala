package stelegram

import io.circe.derivation.Configuration

/** Rename product members only. Discriminators, arbitrary map keys and values stay untouched. */
private[stelegram] object TelegramJson:
  given Configuration = Configuration.default.withSnakeCaseMemberNames
