import assert from 'node:assert/strict'
import { botType, pascal } from '../method-schema.mjs'

// The same Telegram field determines the enum case, wire decoder and handler.
// Keep the original fields in the schema graph so every payload gets its codecs.
export function updates(fields) {
  const [id, ...optional] = fields
  assert(id.key === 'update_id' && id.type === 'nt.UpdateId')
  const events = optional.map(({ key, type }) => {
    const payload = type.match(/^Option\[(\w+)\]$/)?.[1]
    assert(payload, 'Unexpected Update field ' + key + ': ' + type)
    const suffix = pascal(key)
    const variant = ({ message: 'MessageReceived', edited_message: 'MessageEdited' })[key] ?? suffix
    return { key, payload: botType(payload), variant, suffix }
  })
  assert.equal(new Set(events.map(e => e.variant)).size, events.length)

  const update = [
    '/** A [Telegram update](https://core.telegram.org/bots/api#update) with at most one known event. */',
    'final case class Update(',
    '  updateId: nt.UpdateId,',
    '  event: Option[UpdateEvent] = None',
    ')', '',
    'object Update:',
    '  given decoder: Decoder[Update] = Decoder.instance { c =>',
    '    (c.get[nt.UpdateId]("update_id"), UpdateEvent.optional(c)).mapN(Update.apply)',
    '  }'
  ]

  const event = [
    '/** Mutually exclusive payloads of a [Telegram update](https://core.telegram.org/bots/api#update). */',
    'enum UpdateEvent:',
    ...events.map(({ variant, payload }) => payload === 'MessageContent'
      ? '  case ' + variant + '(message: bot.MessageContent) extends UpdateEvent with UpdateEvent.WithMessage'
      : '  case ' + variant + '(value: bot.' + payload + ')'),
    '',
    'object UpdateEvent:', '',
    '  /** Events whose top-level payload is a message, including edits and channel posts. */',
    '  sealed trait WithMessage:',
    '    def message: bot.MessageContent', '',
    '  private def field[A: Decoder](key: String, wrap: A => UpdateEvent): (String, Decoder[UpdateEvent]) =',
    '    key -> Decoder[A].at(key).map(wrap)', '',
    '  private def messageField(key: String, wrap: bot.MessageContent => UpdateEvent): (String, Decoder[UpdateEvent]) =',
    '    key -> Decoder[bot.MessageContent].at(key).emap { message =>',
    '      Either.cond(message.guestQueryId.isDefined == (key == "guest_message"), wrap(message),',
    '        "guest_query_id must be present exactly for guest_message updates")',
    '    }', '',
    '  private val fields = Map(',
    events.map(({ key, variant, payload }) => {
      const read = payload === 'MessageContent' ? 'messageField' : 'field'
      return '    ' + read + '("' + key + '", ' + variant + '.apply)'
    }).join(',\n'),
    '  )', '',
    '  // Ignore unfamiliar fields, but never silently pick one of two known events.',
    '  private[updates] val optional: Decoder[Option[UpdateEvent]] = Decoder.instance { c =>',
    '    c.keys.toList.flatten.flatMap(fields.get) match',
    '      case Nil => Right(None)',
    '      case decode :: Nil => decode(c).map(Some(_))',
    '      case _ => Left(DecodingFailure("Expected at most one Telegram update event", c.history))',
    '  }'
  ]

  const handlers = [
    'package stelegram.polling', '',
    'import stelegram.bot',
    'import stelegram.polling.routing.EventSelector', '',
    'private[polling] trait EventHandlers:', '',
    ...events.flatMap(({ key, payload, suffix, variant }) => [
      '  /** Select the ' + key + ' event. */',
      '  val on' + suffix + ': EventSelector[bot.' + payload + '] =',
      '    EventSelector { case bot.UpdateEvent.' + variant + '(value) => value }', ''
    ])
  ]
  return { update, event, handlers }
}
