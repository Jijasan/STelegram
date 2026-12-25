import assert from 'node:assert/strict'
import { family } from './layout.mjs'
import { pascal } from './method-schema.mjs'

// A reply button has three independent presentation fields and at most one action.
export function keyboardButton(fields, params) {
  const [text, icon, style, ...actions] = fields
  assert.deepEqual([text.id, icon.id, style.id], ['text', 'iconCustomEmojiId', 'style'])
  assert.deepEqual(actions.map(f => f.id), [
    'requestUsers', 'requestChat', 'requestManagedBot', 'requestContact', 'requestLocation', 'requestPoll', 'webApp'
  ], 'Review new Telegram keyboard button actions')

  const variants = actions.map(({ id, type, key }) => {
    const payload = type.match(/^Option\[(\w+(?:\.\w+)?)\]$/)[1]
    const flag = id === 'requestContact' || id === 'requestLocation'
    const name = pascal(key)
    const parameter = flag ? '' : '(' + id + ': bot.' + payload + ')'
    const pattern = flag ? name : name + '(value)'
    return {
      name,
      payload: flag ? undefined : 'bot.' + family(payload) + '.' + payload,
      declaration: '    case ' + name + parameter,
      encode: '      case Action.' + pattern + ' => base.copy(' + id +
        ' = Some(' + (flag ? payload + '(true)' : 'value') + '))',
    }
  })
  const common = ['iconCustomEmojiId: ' + icon.type + ' = None', 'style: Option[KeyboardButton.Style] = None']
  const wire = fields.map(({ id, type }) => {
    const qualified = type.replace(/Option\[(\w+)\]/, 'Option[bot.$1]')
    return id + ': ' + qualified + (type.startsWith('Option[') ? ' = None' : '')
  })

  return [
    'final case class KeyboardButton' + params([
      'text: ' + text.type,
      'action: KeyboardButton.Action = KeyboardButton.Action.Text',
      ...common
    ]) + ':',
    '  def withStyle(value: KeyboardButton.Style): KeyboardButton = copy(style = Some(value))',
    '  def withIcon(id: nt.IconCustomEmojiId): KeyboardButton = copy(iconCustomEmojiId = Some(id))', '',
    'object KeyboardButton:',
    '  enum Action:',
    '    case Text',
    ...variants.map(v => v.declaration), '',
    '  enum Style(val value: nt.Style):',
    '    case Danger extends Style(nt.Style("danger"))',
    '    case Success extends Style(nt.Style("success"))',
    '    case Primary extends Style(nt.Style("primary"))', '',
    '  // Keep the original label-first constructors available to callers.',
    '  sealed abstract class SimpleButton(action: Action):',
    '    def apply(text: nt.Text, ' + common.join(', ') + '): KeyboardButton =',
    '      KeyboardButton(text, action, iconCustomEmojiId, style)', '',
    '  sealed abstract class ButtonWith[A](action: A => Action):',
    '    def apply(text: nt.Text, value: A, ' + common.join(', ') + '): KeyboardButton =',
    '      KeyboardButton(text, action(value), iconCustomEmojiId, style)', '',
    '  object Text extends SimpleButton(Action.Text)',
    ...variants.map(({ name, payload }) => {
      if (!payload) return '  object ' + name + ' extends SimpleButton(Action.' + name + ')'
      const factory = '  object ' + name + ' extends ButtonWith[' + payload + '](Action.' + name + '.apply)'
      return name === 'RequestPoll'
        ? factory + ':\n    def apply(text: nt.Text): KeyboardButton = apply(text, bot.KeyboardButtonPollType.AnyPoll)'
        : factory
    }), '',
    '  // Telegram flattens the selected action into the same object as the label.',
    '  private final case class Wire' + params(wire, '  '), '',
    '  private val wireEncoder = ConfiguredEncoder.derived[Wire]',
    '  given encoder: Encoder.AsObject[KeyboardButton] = wireEncoder.contramapObject { key =>',
    '    val base = Wire(key.text, key.iconCustomEmojiId, key.style.map(_.value))',
    '    key.action match',
    '      case Action.Text => base',
    ...variants.map(v => v.encode),
    '  }'
  ]
}

export function keyboardButtonPollType(fields) {
  assert.deepEqual(fields.map(f => f.key), ['type'])
  return [
    'enum KeyboardButtonPollType:',
    '  case AnyPoll, Regular, Quiz', '',
    'object KeyboardButtonPollType:',
    '  private final case class Wire(`type`: Option[nt.Type])', '',
    '  private val wireEncoder = ConfiguredEncoder.derived[Wire]',
    '  given encoder[A <: KeyboardButtonPollType]: Encoder.AsObject[A] = wireEncoder.contramapObject {',
    '    case AnyPoll => Wire(None)',
    '    case Regular => Wire(Some(nt.Type("regular")))',
    '    case Quiz => Wire(Some(nt.Type("quiz")))',
    '  }'
  ]
}
