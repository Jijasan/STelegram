import assert from 'node:assert/strict'
import { pascal } from './method-schema.mjs'

// A reply button has three independent presentation fields and at most one action.
export function keyboardButton(fields, params) {
  const [text, icon, style, ...actions] = fields
  assert.deepEqual([text.id, icon.id, style.id], ['text', 'iconCustomEmojiId', 'style'])
  assert.deepEqual(actions.map(f => f.id), [
    'requestUsers', 'requestChat', 'requestManagedBot', 'requestContact', 'requestLocation', 'requestPoll', 'webApp'
  ], 'Review new Telegram keyboard button actions')

  const variants = [{ name: 'Text' }, ...actions.map(({ id, type, key }) => {
    const payload = type.match(/^Option\[(\w+(?:\.\w+)?)\]$/)[1]
    const flag = id === 'requestContact' || id === 'requestLocation'
    const defaultPoll = id === 'requestPoll' ? ' = bot.KeyboardButtonPollType.AnyPoll' : ''
    return {
      name: pascal(key),
      parameter: flag ? undefined : id + ': bot.' + payload + defaultPoll,
      assignment: id + ' = Some(' + (flag ? payload + '(true)' : 'button.' + id) + ')',
    }
  })]
  const common = ['iconCustomEmojiId: ' + icon.type + ' = None', 'style: Option[KeyboardButton.Style] = None']
  const wire = fields.map(({ id, type }) => {
    const qualified = type.replace(/Option\[(\w+)\]/, 'Option[bot.$1]')
    return id + ': ' + qualified + (type.startsWith('Option[') ? ' = None' : '')
  })

  return [
    'enum KeyboardButton:',
    '  def text: nt.Text',
    '  def iconCustomEmojiId: Option[nt.IconCustomEmojiId]',
    '  def style: Option[KeyboardButton.Style]', '',
    ...variants.map(({ name, parameter }) => '  case ' + name +
      params(['text: nt.Text', ...(parameter ? [parameter] : []), ...common], '  ')), '',
    '  def withStyle(value: KeyboardButton.Style): KeyboardButton = decorated(iconCustomEmojiId, Some(value))',
    '  def withIcon(id: nt.IconCustomEmojiId): KeyboardButton = decorated(Some(id), style)', '',
    '  private def decorated(icon: Option[nt.IconCustomEmojiId], color: Option[KeyboardButton.Style]): KeyboardButton =',
    '    this match',
    ...variants.map(({ name }) => '      case b: KeyboardButton.' + name +
      ' => b.copy(iconCustomEmojiId = icon, style = color)'), '',
    'object KeyboardButton:',
    '  enum Style(val value: nt.Style):',
    '    case Danger extends Style(nt.Style("danger"))',
    '    case Success extends Style(nt.Style("success"))',
    '    case Primary extends Style(nt.Style("primary"))', '',
    '  def apply(text: nt.Text): KeyboardButton = Text(text)', '',
    '  // Keep the flat Telegram fields private. The public cases select exactly one shape.',
    '  private final case class Wire' + params(wire, '  '), '',
    '  private val wireEncoder = ConfiguredEncoder.derived[Wire]',
    '  given encoder[A <: KeyboardButton]: Encoder.AsObject[A] = wireEncoder.contramapObject { key =>',
    '    val base = Wire(key.text, key.iconCustomEmojiId, key.style.map(_.value))',
    '    key match',
    ...variants.map(({ name, parameter, assignment }) => '      case ' + (parameter ? 'button' : '_') +
      ': ' + name + ' => base' + (assignment ? '.copy(' + assignment + ')' : '')),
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
