import assert from 'node:assert/strict'

export function miniApps(html, { emit, scalar, ident, params, strip, pascal }) {
  const reference = 'https://core.telegram.org/bots/webapps'
  const anchors = {
    WebApp: 'initializing-mini-apps', OpenLinkOptions: 'initializing-mini-apps',
    ColorScheme: 'initializing-mini-apps', InlineChatType: 'initializing-mini-apps',
    PopupButtonType: 'popupbutton', BottomButtonType: 'bottombutton',
    ButtonPosition: 'bottombutton', BottomButtonParams: 'bottombutton',
    BiometricType: 'biometricmanager', ChatType: 'webappchat', LaunchChatType: 'webappinitdata',
    ImpactStyle: 'hapticfeedback', NotificationType: 'hapticfeedback',
    ServerlessError: 'serverless', JsonValue: 'serverless'
  }
  function write(name, ...lines) {
    const anchor = anchors[name] ?? (models.has(name) ? name.toLowerCase() : 'events-available-for-mini-apps')
    assert(html.includes('name="' + anchor + '"'), name)
    emit('miniapp', name, reference,
      '/** [Telegram Mini Apps · ' + name + '](' + reference + '#' + anchor + ') */', ...lines)
  }
  const models = new Map()
  const events = new Map()
  let section
  for (const [part] of html.matchAll(/<h[34]>.*?<\/h[34]>|<table\b[\s\S]*?<\/table>/g)) {
    if (part.startsWith('<h')) {
      section = strip(part)
      continue
    }
    const [header, ...rows] = [...part.matchAll(/<tr>([\s\S]*?)<\/tr>/g)].map(([, row]) =>
      [...row.matchAll(/<t[hd]>([\s\S]*?)<\/t[hd]>/g)].map(([, cell]) => strip(cell)))
    assert(rows.length && rows.every(row => row.length === header.length), section)
    if (header[0] === 'eventType') {
      for (const [event, description] of rows) events.set(event, description)
      continue
    }
    assert.equal(header.join(), 'Field,Type,Description', section)
    let name = section === 'Initializing Mini Apps' ? 'WebApp' : section
    if (section === 'Serverless' && rows[0][0] === 'message') name = 'ServerlessError'
    assert(!models.has(name), name)
    models.set(ident(name), rows.filter(([, type]) => type !== 'Function'))
  }
  assert(models.has('WebAppInitData') && models.has('WebApp') && events.has('activated'))

  // Literal domains and inline objects are described in prose, outside the type column.
  const literals = {
    ColorScheme: 'light dark',
    PopupButtonType: 'default ok close cancel destructive',
    BottomButtonType: 'main secondary',
    ButtonPosition: 'left right top bottom',
    BiometricType: 'finger face unknown',
    ChatType: 'group supergroup channel',
    LaunchChatType: 'sender private group supergroup channel',
    InlineChatType: 'users bots groups channels',
    ImpactStyle: 'light medium heavy rigid soft',
    NotificationType: 'error success warning',
    InvoiceStatus: 'paid cancelled failed pending',
    AccessStatus: 'allowed cancelled',
    ContactStatus: 'sent cancelled',
    DownloadStatus: 'downloading cancelled',
    HomeScreenStatus: 'unsupported unknown added missed',
    FullscreenError: 'UNSUPPORTED ALREADY_FULLSCREEN',
    ShareMessageError: 'UNSUPPORTED MESSAGE_EXPIRED MESSAGE_SEND_FAILED USER_DECLINED UNKNOWN_ERROR',
    EmojiStatusError: 'UNSUPPORTED SUGGESTED_EMOJI_INVALID DURATION_INVALID USER_DECLINED SERVER_ERROR UNKNOWN_ERROR'
  }
  for (const [name, values] of Object.entries(literals)) {
    write(name, 'type ' + name + ' = ' + values.split(' ').map(v => JSON.stringify(v)).join(' | '))
  }
  const overrides = {
    'WebApp.colorScheme': 'ColorScheme',
    'PopupButton.type': 'PopupButtonType',
    'BottomButton.type': 'BottomButtonType',
    'BottomButton.position': 'ButtonPosition',
    'BiometricManager.biometricType': 'BiometricType',
    'WebAppChat.type': 'ChatType',
    'WebAppInitData.chat_type': 'LaunchChatType',
    'ServerlessError.parameters': 'Map[nt.JsonKey, JsonValue]'
  }
  const nt = (key, base = 'String') => scalar('MiniApp', key, base)
  write('JsonValue', 'enum JsonValue:',
    '  case Null',
    '  case Bool(value: ' + nt('json_boolean', 'Boolean') + ')',
    '  case Number(value: ' + nt('json_number', 'BigDecimal') + ')',
    '  case Text(value: ' + nt('json_string') + ')',
    '  case Array(values: Vector[JsonValue])',
    '  case Obj(fields: Map[' + nt('json_key') + ', JsonValue])')

  function fieldType(owner, key, type) {
    const override = overrides[owner + '.' + key]
    if (override) return override
    if (models.has(type)) return type
    if (type.startsWith('Array of ')) return 'Vector[' + fieldType(owner, key, type.slice(9)) + ']'
    if (type === 'True') return 'true'
    const base = { String: 'String', Integer: 'Long', Float: 'Double', Boolean: 'Boolean' }[type]
    assert(base, owner + '.' + key + ' ' + type)
    if (/^[xyz]$/.test(key) || key === 'type') key = owner + '_' + key
    return scalar(owner.replace(/^WebApp/, ''), key, base)
  }

  for (const [name, rows] of models) {
    const fields = rows.map(([rawKey, type, desc]) => {
      const key = rawKey.replace(/ NEW$/, '')
      const optional = /^Optional\./.test(desc) || /null if|Not defined for/.test(desc)
      const t = fieldType(name, key, type)
      if (optional && t.startsWith('Map[')) return ident(key) + ': ' + t + ' = Map.empty'
      return ident(key) + ': ' + (optional ? 'Option[' + t + '] = None' : t)
    })
    write(name, 'final case class ' + name + params(fields))
  }
  write('OpenLinkOptions', 'final case class OpenLinkOptions(try_instant_view: Option[' +
    nt('try_instant_view', 'Boolean') + '] = None)')
  const buttonFields = models.get('BottomButton').filter(([key]) => !['type', 'isProgressVisible'].includes(key))
  write('BottomButtonParams', 'final case class BottomButtonParams' + params(buttonFields.map(([key, type]) =>
    key.replace(/[A-Z]/g, c => '_' + c.toLowerCase()) + ': Option[' + fieldType('BottomButton', key, type) + '] = None')))

  const payloads = {
    viewportChanged: 'isStateStable: ' + nt('isStateStable', 'Boolean'),
    invoiceClosed: 'url: ' + nt('url') + ', status: InvoiceStatus',
    popupClosed: 'button_id: Option[' + scalar('PopupButton', 'id', 'String') + '] = None',
    qrTextReceived: 'data: ' + nt('qr_text'),
    clipboardTextReceived: 'data: Option[' + nt('clipboard_text') + '] = None',
    writeAccessRequested: 'status: AccessStatus',
    contactRequested: 'status: ContactStatus',
    biometricAuthRequested: 'isAuthenticated: ' + nt('isAuthenticated', 'Boolean') +
      ', biometricToken: Option[' + nt('biometricToken') + '] = None',
    biometricTokenUpdated: 'isUpdated: ' + nt('isUpdated', 'Boolean'),
    fullscreenFailed: 'error: FullscreenError',
    homeScreenChecked: 'status: HomeScreenStatus',
    accelerometerFailed: 'error: "UNSUPPORTED"',
    deviceOrientationFailed: 'error: "UNSUPPORTED"',
    gyroscopeFailed: 'error: "UNSUPPORTED"',
    locationRequested: 'locationData: Option[LocationData] = None',
    shareMessageFailed: 'error: ShareMessageError',
    emojiStatusFailed: 'error: EmojiStatusError',
    emojiStatusAccessRequested: 'status: AccessStatus',
    fileDownloadRequested: 'status: DownloadStatus'
  }
  const cases = []
  for (const [event, desc] of events) {
    const fields = payloads[event]
    assert.equal(Boolean(fields), !desc.includes('receives no parameters'), event)
    cases.push('  case ' + pascal(event) + (fields ? '(' + fields + ')' : ''))
  }
  for (const event of Object.keys(payloads)) assert(events.has(event), event)
  write('MiniAppEvent', 'enum MiniAppEvent:', ...cases)
  console.log('Mini Apps:', models.size, 'object tables,', events.size, 'events')
}
