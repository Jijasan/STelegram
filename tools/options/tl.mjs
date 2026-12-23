import assert from 'node:assert/strict'
import { pascal } from '../method-schema.mjs'

// A TL presence bit applies to every field using that bit, including ?true markers.
const names = new Map([
  ['live_photo video', 'livePhoto'],
  ['requests_pending recent_requesters', 'joinRequests'],
  ['views forwards', 'statistics'],
  ['setup_password_required otherwise_relogin_days', 'passwordSetup'],
  ['request_chat_title request_chat_date', 'chatRequest'],
  ['business_bot_id business_bot_manage_url', 'businessBot'],
  ['personal_channel_id personal_channel_message', 'personalChannel'],
  ['stars_my_pending_rating stars_my_pending_rating_date', 'pendingRating'],
  ['unconfirmed date device location', 'confirmation'],
  ['suggested_lang_code lang_pack_version base_lang_pack_version', 'languagePack'],
  ['embed_url embed_type', 'embed'],
  ['embed_width embed_height', 'embedSize'],
  ['has_password current_algo srp_B srp_id', 'passwordState'],
  ['new_algo new_password_hash hint', 'newPassword'],
  ['thumbs thumb_dc_id thumb_version', 'thumbnails'],
  ['bot bot_info_version', 'botInfo'],
  ['restricted restriction_reason', 'restrictions'],
  ['kicked_count banned_count', 'removals'],
  ['migrated_from_chat_id migrated_from_max_id', 'migration'],
  ['saved_from_peer saved_from_msg_id', 'savedSource'],
  ['url webpage_id', 'link'],
  ['w h', 'size'],
  ['max_tip_amount suggested_tip_amounts', 'tips'],
  ['native_provider native_params', 'nativeProvider'],
  ['self inviter_id', 'selfInvite'],
  ['peer msg_id', 'source'],
  ['added_by date', 'author'],
  ['voters recent_voters', 'totals'],
  ['solution solution_entities', 'explanation'],
  ['token app_sandbox', 'device'],
  ['second_background_color rotation', 'gradient'],
  ['browser platform ip region', 'requester'],
  ['wallpaper wallpaper_settings', 'wallpaperInfo'],
  ['broadcast_id broadcast_post', 'broadcast'],
  ['comments channel_id', 'commentThread'],
  ['video_channel video_quality', 'video'],
  ['min_display_duration max_display_duration', 'displayDuration'],
  ['around_animation center_icon', 'effects'],
  ['show_in_attach_menu peer_types', 'menu'],
  ['trial_remains_num trial_remains_until_date', 'trial'],
  ['crypto_currency crypto_amount', 'cryptoPayment'],
  ['title performer', 'album'],
  ['play_integrity_project_id play_integrity_nonce', 'playIntegrity'],
  ['receipt push_timeout', 'pushNotification'],
  ['currency amount', 'payment'],
  ['giveaway giveaway_msg_id', 'giveawaySource'],
  ['my_boost my_boost_slots', 'currentBoost'],
  ['first_name last_name', 'name'],
  ['country text', 'details'],
  ['transaction_date transaction_url', 'payment'],
  ['starref_peer starref_amount', 'referral'],
  ['ads_proceeds_from_date ads_proceeds_to_date', 'adPeriod'],
  ['limited availability_remains availability_total', 'supply'],
  ['sold_out first_sale_date last_sale_date', 'salePeriod'],
  ['limited_per_user per_user_total per_user_remains', 'userLimit'],
  ['auction auction_slug gifts_per_round auction_start_date', 'auctionInfo'],
  ['availability_resale resell_min_stars', 'resale'],
  ['upgraded upgrade_msg_id', 'upgrade'],
  ['peer saved_id', 'savedGift'],
  ['value_amount value_currency value_usd_amount', 'valuation'],
  ['attributes attributes_hash', 'attributesInfo'],
  ['last_sale_date last_sale_price', 'lastSale'],
  ['fragment_listed_count fragment_listed_url', 'listing'],
  ['bid_amount bid_date min_bid_amount bid_peer', 'bid'],
])

// A few TL fields have separate bits but describe alternative payloads.
// Validate the field names against the layer before emitting each constructor.
const callback = { name: 'payload', cases: { Data: 'data', Game: 'game_short_name' } }
const giveaway = { name: 'prize', cases: { Premium: 'months', Stars: 'stars' } }
const part = { name: 'part', cases: { Whole: '', Task: 'todo_item_id', Poll: 'poll_option' }, fallback: 'Whole' }
const quote = { name: 'quotation', cases: { Absent: '', Text: 'quote_text quote_entities? quote_offset?' }, fallback: 'Absent' }
const geo = { name: 'tracking', cases: { Static: '', Live: 'period heading? proximity_notification_radius?' }, fallback: 'Static' }
const document = 'data front_side selfie? translation?'
const twoSides = 'data front_side reverse_side selfie? translation?'
const proof = 'files translation?'
const passport = {
  name: 'element', replaces: ['type'],
  cases: {
    PersonalDetails: 'data', Address: 'data', Passport: document, InternalPassport: document,
    IdentityCard: twoSides, DriverLicense: twoSides, UtilityBill: proof, BankStatement: proof,
    RentalAgreement: proof, PassportRegistration: proof, TemporaryRegistration: proof, Plain: 'plain_data'
  }
}
const choices = {
  poll: [{ name: 'deadline', cases: { Open: '', After: 'close_period', At: 'close_date' }, fallback: 'Open' }],
  botInlineMessageMediaGeo: [geo],
  inputBotInlineMessageMediaGeo: [geo],
  messageActionBotAllowed: [{
    name: 'reason', replaces: ['attach_menu', 'from_request'], fallback: 'Unspecified',
    cases: { Unspecified: '', AttachmentMenu: '', Request: '', Login: 'domain', MiniApp: 'app' }
  }],
  messageActionSuggestedPostApproval: [{
    name: 'decision', replaces: ['rejected', 'balance_too_low'],
    cases: { Approved: '', InsufficientBalance: '', Rejected: 'reject_comment?' }
  }],
  messageActionConferenceCall: [{
    name: 'participation', replaces: ['active', 'missed'], fallback: 'Unspecified',
    cases: { Unspecified: '', Active: '', Missed: '', Left: 'duration' }
  }],
  updateBotCallbackQuery: [callback],
  updateInlineBotCallbackQuery: [callback],
  messageMediaGiveaway: [giveaway],
  messageMediaGiveawayResults: [giveaway],
  inputReplyToMessage: [part, quote],
  messageReplyHeader: [part, quote],
  botInlineMediaResult: [{ name: 'media', cases: { Other: '', Photo: 'photo', Document: 'document' }, fallback: 'Other' }],
  secureValue: [passport],
  inputSecureValue: [passport]
}

export function tlFields(constructor, variant, fields) {
  const groups = Object.groupBy(fields, field => field.bit)
  const declarations = []
  const definitions = []
  const consumed = new Set()
  for (const { name, cases, fallback, replaces = [] } of choices[constructor] ?? []) {
    const type = pascal(name)
    const ref = variant + '.' + type
    declarations.push(name + ': ' + ref + (fallback ? ' = ' + ref + '.' + fallback : ''))
    definitions.push('', '    enum ' + type + ':')
    for (const key of replaces) {
      assert(fields.some(f => f.key === key))
      consumed.add(key)
    }
    for (const [label, tokens] of Object.entries(cases)) {
      const payload = tokens.split(' ').filter(Boolean).map(token => {
        const key = token.replace('?', '')
        const f = fields.find(f => f.key === key)
        assert(f?.bit && groups[f.bit].length === 1, constructor + '.' + key)
        consumed.add(f.key)
        return token.endsWith('?') ? f.declaration : f.id + ': ' + f.type
      })
      definitions.push('      case ' + label + (payload.length ? '(' + payload.join(', ') + ')' : ''))
    }
  }
  for (const field of fields) {
    if (consumed.has(field.key)) continue
    const group = groups[field.bit]
    if (!field.bit || group.length === 1) {
      declarations.push(field.declaration)
      continue
    }
    if (group[0] !== field) continue
    const name = names.get(group.map(f => f.key).join(' '))
    assert(name, 'Name the shared flag ' + constructor + '.' + field.bit)
    const type = pascal(name)
    const values = group.filter(f => !f.marker).map(f => f.id + ': ' + f.type)
    assert(values.length)
    declarations.push(name + ': ' + variant + '.' + type + ' = ' + variant + '.' + type + '.Absent')
    definitions.push('', '    /** ' + field.bit + ' controls ' + group.map(f => f.key).join(', ') + '. */',
      '    enum ' + type + ':', '      case Absent', '      case Present(' + values.join(', ') + ')')
  }
  assert.equal(new Set(declarations.map(d => d.split(':')[0])).size, declarations.length, constructor)
  return { declarations, companion: definitions.length ? ['', '  object ' + variant + ':', ...definitions] : [] }
}
