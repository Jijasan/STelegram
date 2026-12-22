import assert from 'node:assert/strict'

// The first matching family owns a type. More specific families precede their parents.
const families = [
  ['platform.common.reports.options', /ReportOption/],
  ['platform.identity.passport.values', /SecureValue(?:Type|Hash|Error)/],
  ['messaging.events.stats.messages', /MessageViews$|MessagePeerVote|PostInteractionCounters/],
  ['commerce.payments.credentials', /BankCardOpenUrl/],
  ['chats.groups.peers.folders', /FolderPeer/],
  ['platform.identity.passport', /^SecureValueError/],
  ['platform.identity.users.profiles', /ProfileTab|UserStatus|Username|AccountDaysTTL/],
  ['platform.identity.users.contacts.imports', /ImportedContact|InputContact|ExportedContact|PopularContact|SavedContact/],
  ['platform.identity.security.credentials', /^Secure(?:Credentials|Pass|Plain|Required|Secret)/],
  ['platform.identity.security.authorization', /Authorization|UrlAuth/],
  ['platform.bots.verification', /BotVerif/],
  ['platform.bots.attachments.icons', /AttachMenuBotIcon/],
  ['platform.common.network.servers', /Cdn|NearestDc|DcOption/],
  ['media.assets.files.documents', /^Document|^InputDocument/],
  ['media.assets.photos.wallpapers', /WallPaper/],
  ['media.assets.stickers.inputs', /^InputSticker/],
  ['media.inputs', /^InputSingleMedia/],
  ['media.stories.views', /^(?:StoryView|RecentStory|PeerStories|FoundStory)/],
  ['messaging.messages.composition.ai', /AiCompose/],
  ['messaging.messages.search.results', /^Search/],
  ['messaging.content.inline.queries.inputs', /^InputBotInline/],
  ['messaging.content.inline.queries', /InlineQueryPeer/],
  ['messaging.events.stats.groups', /StatsGroup/],
  ['messaging.events.stats', /MessagePeerVote|MessageViews$/],
  ['messaging.reactions.settings', /PaidReactionPrivacy|ReactionNotifications|ReactionsNotify|SavedReaction/],
  ['messaging.reactions.messages', /MessagePeerReaction|MessageReactor|MessageReactions|StoryReaction/],
  ['chats.appearance.themes', /InputTheme/],
  ['chats.groups.peers.inputs', /RequestPeerType|SendAsPeer/],
  ['chats.groups.calls.participants', /GroupCallParticipant/],
  ['chats.groups.channels', /InputChannel|ChannelMessagesFilter/],
  ['chats.groups.dialogs.filters', /DialogFilter/],
  ['chats.members.invitations.lists', /Chatlist/],
  ['chats.members.permissions.log', /ChannelAdminLog/],
  ['commerce.business.links', /BusinessChatLink|BusinessIntro/],
  ['commerce.gifts.auctions.states', /Gift.*Auction.*State/],
  ['commerce.gifts.settings', /Gift.*(?:Settings|Option|Price)|InputCollectible/],
  ['commerce.payments.credentials', /PaymentCredentials|PaymentRequestedInfo|PaymentSavedCredentials|StorePaymentPurpose/],
  ['commerce.payments.stars.referrals', /StarRef|AffiliateInfo/],
  ['commerce.payments.stars.subscriptions', /PremiumSubscription|StarsSubscription/],
  ['commerce.payments.stars.offers', /StarsGiveaway|StarsTopup/],
  ['commerce.payments.stars', /StarsTransactionPeer/],
  ['commerce.promotions', /SponsoredPeer/],
  ['platform.bots.scopes.groups', /^BotCommandScopeAll/],
  ['platform.bots.scopes', /BotCommandScope/],
  ['platform.bots.managed', /ManagedBot|BotAccess|BotSubscription/],
  ['platform.bots.attachments', /AttachMenu/],
  ['platform.bots.applications', /BotApp|BotPreview|BotVerif/],
  ['platform.apps.widgets.queries', /WidgetQueryType/],
  ['platform.apps.widgets', /WidgetQuery/],
  ['chats.boosts.sources', /BoostSource/],
  ['chats.appearance.themes', /ChatShareTheme/],
  ['chats.appearance.backgrounds.fills', /BackgroundFill/],
  ['chats.appearance.backgrounds', /BackgroundType/],
  ['chats.appearance', /ChatBackground|ChatTheme/],
  ['chats.forums.direct', /DirectMessagesTopic/],
  ['chats.members.roles.restrictions', /ChatMember(?:Restricted|Left|Banned)/],
  ['chats.groups.community.shared', /SharedUser|UsersShared|ChatShared/],
  ['chats.groups.calls', /GroupCall/],
  ['chats.groups.dialogs', /Dialog/],
  ['chats.groups.peers.notifications', /NotifyPeer|PeerNotify/],
  ['chats.groups.peers.ranking', /TopPeer/],
  ['chats.groups.peers.inputs', /Input.*Peer|RequestedPeer|FolderPeer/],
  ['chats.groups.peers', /Peer/],
  ['messaging.content.polls.media', /PollMedia/],
  ['messaging.content.keyboards.requests', /KeyboardButton(?:Request|Poll)|RequestPeer/],
  ['messaging.content.inline.cached.visual', /^InlineQueryResultCached(?:Photo|Gif|Mpeg4Gif|Video|Sticker)/],
  ['messaging.content.inline.results.visual', /^InlineQueryResult(?:Photo|Gif|Mpeg4Gif|Video)$/],
  ['messaging.content.inline.results.places', /^InlineQueryResult(?:Contact|Location|Venue)$/],
  ['messaging.content.inline.results.files', /^InlineQueryResult(?:Audio|Voice|Document)$/],
  ['messaging.content.inline.inputs.places', /^Input(?:Location|Venue|Contact)MessageContent/],
  ['messaging.content.tasks.events', /ChecklistTasks/],
  ['messaging.content.rich.pages.layout', /Page(?:List|Table)/],
  ['messaging.content.rich.pages', /^Page/],
  ['messaging.content.rich.text.contacts', /^RichText(?:Mention|TextMention|Email|Phone)/],
  ['messaging.content.rich.text.contacts.financial', /^RichText(?:Ton|Bank)/],
  ['messaging.messages.inaccessible', /InaccessibleMessage/],
  ['messaging.messages.composition', /AiCompose|DraftMessage|InputMessage/],
  ['messaging.events.video', /VideoChat/],
  ['messaging.events.stats', /Stats|InteractionCounters/],
  ['messaging.events.read', /OutboxRead|ReceivedNotify|ReadParticipant|FactCheck/],
  ['messaging.events.calls', /PhoneCall|PhoneConnection/],
  ['messaging.messages.posts.charges', /PaidMessage|DirectMessagePrice/],
  ['media.assets.photos.profiles', /ProfilePhoto|ChatPhoto/],
  ['media.assets.paid.transactions', /PaidMediaInfo|PaidMediaPurchased/],
  ['media.assets.stickers', /MaskCoords/],
  ['media.assets.files.web', /WebDocument|WebPage|WebFile/],
  ['media.assets.files.encrypted', /EncryptedFile|SecureFile/],
  ['media.stories.areas.interactive', /StoryAreaType(?:UniqueGift|SuggestedReaction|Link|Weather)/],
  ['media.entertainment.games', /Game|Dice|HighScore/],
  ['media.entertainment.emoji', /^EmojiType/],
  ['media.entertainment.effects', /AvailableEffect|EmojiKeyword|EmojiLanguage/],
  ['commerce.payments.shipping', /Shipping|OrderInfo|Checkout|PostAddress/],
  ['commerce.payments.partners.services', /TransactionPartner(?:Telegram|Fragment|Affiliate)/],
  ['commerce.wallet', /TonWallet|TonNft/],
  ['commerce.gifts.unique.appearance', /UniqueGift(?:Backdrop|Colors|Model|Symbol)/],
  ['commerce.gifts.auctions', /Gift.*Auction/],
  ['commerce.business.hours', /OpeningHours|WorkHours/],
  ['commerce.business.recipients', /Business.*Recipient/],
  ['commerce.business.messages', /Business.*Message/],
  ['commerce.business', /BusinessLocation/],
  ['platform.identity.errors.files', /PassportElementError(?:Translation)?Files?/],
  ['platform.identity.errors.images', /PassportElementError(?:Front|Reverse|Selfie)/],
  ['platform.identity.passport', /PassportFile/],
  ['platform.identity.security.passkeys', /Passkey|EmailVerif/],
  ['platform.identity.security.privacy', /Privacy/],
  ['platform.identity.users.contacts', /Contact/],
  ['platform.common.data', /JSON|Null/],
  ['platform.common.reports', /Report|Error|PendingSuggestion/],
  ['platform.common.settings', /AutoSave|CodeSettings|NotificationSound/],
  ['platform.common.network', /NearestDc|Timezone|SmsJob/],
  ['platform.common.network.language', /LangPack/],
  ['commerce.gifts.owned', /OwnedGift|SavedStarGift/],
  ['commerce.gifts.unique', /UniqueGift|StarGiftAttribute/],
  ['commerce.gifts', /Gift/],
  ['media.inputs.paid', /^InputPaidMedia/],
  ['media.inputs.places', /^InputMedia(?:Location|Venue|Link)/],
  ['media.inputs.visual', /^InputMedia(?:Photo|LivePhoto|Animation|Video)/],
  ['media.inputs', /^InputMedia/],
  ['platform.identity.errors', /PassportElementError/],
  ['messaging.content.rich.text.links', /^RichText(?:Anchor|Reference|Url)/],
  ['messaging.content.rich.text.styles', /^RichText(?:Bold|Italic|Underline|Strikethrough|Spoiler)/],
  ['messaging.content.rich.text.symbols', /^RichText(?:Hashtag|Cashtag|BotCommand|CustomEmoji|Button)/],
  ['messaging.content.rich.text.scripts', /^RichText(?:Subscript|Superscript|Mathematical|Marked)/],
  ['messaging.content.rich.text', /^(?:Input)?RichText/],
  ['messaging.content.rich.input', /^InputRichBlock/],
  ['messaging.content.rich.blocks', /^RichBlock/],
  ['messaging.content.rich.messages', /RichMessage/],
  ['messaging.content.inline.cached', /^InlineQueryResultCached/],
  ['messaging.content.inline.results', /^InlineQueryResult/],
  ['messaging.content.inline.inputs', /^Input.*MessageContent$/],
  ['messaging.content.inline.queries', /InlineQuery|InlineResult|InlineMessage|CallbackQuery|BotInline|InlineBot/],
  ['messaging.content.polls.options', /PollOption/],
  ['messaging.content.polls.answers', /PollAnswer|PollVote|PollResult/],
  ['messaging.content.polls', /Poll/],
  ['messaging.content.tasks', /Checklist|Todo/],
  ['messaging.content.keyboards.inline', /InlineKeyboard|CopyTextButton|LoginUrl|DisabledButton/],
  ['messaging.content.keyboards', /Keyboard|ForceReply|ReplyMarkup|SwitchInline/],
  ['messaging.reactions.types', /^ReactionType/],
  ['messaging.reactions', /Reaction/],
  ['messaging.routing.origins', /MessageOrigin|FwdHeader|Forward/],
  ['messaging.routing.replies', /Reply|TextQuote|Inaccessible|Ephemeral/],
  ['messaging.messages.posts.payments', /SuggestedPost.*(?:Paid|Refunded|Price)|PaidMessage|DirectMessagePrice/],
  ['messaging.messages.posts', /SuggestedPost|QuickReply|ScheduledMessage/],
  ['messaging.events', /AutoDelete|Proximity|GenerationStopped|VideoChat|WriteAccess|SentGuest|MessageAction/],
  ['media.stories.areas', /StoryArea|MediaArea|AreaPosition/],
  ['media.stories', /Stor(?:y|ies)/],
  ['media.assets.paid', /PaidMedia|ExtendedMedia/],
  ['media.assets.stickers', /Sticker|MaskPosition/],
  ['media.assets.photos', /Photo|PhotoSize|VideoSize|Wallpaper|WallPaper/],
  ['media.assets.recordings.audio', /Voice|Audio|Music|Ringtone/],
  ['media.assets.recordings.video', /Video|Animation|Gif$/],
  ['media.assets.files', /File|Document|Upload|Download|Storage|WebPage/],
  ['media.places', /Location|Venue|GeoPoint|GeoChat|Address|GeoLive/],
  ['media.entertainment', /Game|Dice|Emoji|Emoticon|Effect/],
  ['commerce.payments.partners', /TransactionPartner/],
  ['commerce.payments.withdrawals', /Withdrawal|Revenue/],
  ['commerce.payments.stars', /Star|Affiliate|Subscription|Premium/],
  ['commerce.payments', /Payment|Price|Invoice|Transaction|Currency|TipAmount|BankCard/],
  ['commerce.wallet', /Ton[A-Z]|Wallet|Nft|Blockchain/],
  ['commerce.promotions', /Giveaway|Prize|Promo|Auction|Sponsored/],
  ['commerce.business', /Business|BotRights|ConnectedBot/],
  ['chats.appearance.backgrounds', /Background/],
  ['chats.appearance', /Theme|Color|Appearance/],
  ['chats.members.roles', /ChatMember(?:Owner|Administrator|Member|Restricted|Left|Banned)/],
  ['chats.members.invitations', /Invite|JoinRequest|Chatlist/],
  ['chats.members.permissions', /Rights|Permission|Banned|Admin|Restriction/],
  ['chats.members', /ChatMember|ChatOwner|Participant|Member/],
  ['chats.forums.general', /GeneralForumTopic/],
  ['chats.forums', /Topic|Forum/],
  ['chats.boosts', /Boost/],
  ['chats.groups.community', /Community/],
  ['chats.groups', /Chat|Channel|Group|Dialog|Peer/],
  ['platform.bots.menu', /MenuButton|BotMenu/],
  ['platform.bots', /Bot|Command/],
  ['platform.identity.passport', /Passport|EncryptedCredentials|SecureValue|SecureData|SecureFile/],
  ['platform.identity.security', /Password|Auth|Login|Privacy|Secure|Encrypted|Token|PhoneCode|Recovery|Session|SentCode/],
  ['platform.identity.users', /User|Contact|Birth|Profile|Account|Status|Name|Birthday/],
  ['platform.apps.widgets', /Widget/],
  ['platform.apps', /WebApp|App|WebView/],
  ['platform.common.network', /Config|DcOption|Transport|Server|Proxy|Cdn|LangPack|Country|TimeZone|Network/],
  ['platform.updates', /Update|Webhook|ResponseParameters|Difference|State/],
  ['messaging.messages.entities', /Entity|Text|Link|Preview/],
  ['messaging.messages.search', /Search|Filter|History|Recent|Folder|Pinned/],
  ['messaging.messages', /Message|Draft|Dialog|SendAs/],
]

export function family(name) {
  const block = name.match(/^(Input)?RichBlock(.+)$/)
  if (block) {
    const root = block[1] ? 'messaging.content.rich.input.' : 'messaging.content.rich.blocks.'
    const part = block[2]
    if (/Animation|Audio|Document|Photo|Video/.test(part)) return root + 'media'
    if (/List|Table|Details/.test(part)) return root + 'structures'
    if (/Quotation|Caption|Voice/.test(part)) return root + 'quotes'
    if (/Collage|Slideshow|Map|Buttons|Thinking/.test(part)) return root + 'layouts'
    if (/Paragraph|SectionHeading|Preformatted|Footer|Divider/.test(part)) return root + 'text'
  }
  return families.find(([, pattern]) => pattern.test(name))?.[0] ?? 'platform.common'
}

const namespaces = {
  'access': 'auth account contacts users',
  'conversations': 'messages channels chatlists phone updates',
  'assets': 'storage photos upload stickers stories',
  'services': 'payments premium fragment smsjobs',
  'system': 'stats bots help aicompose'
}

export function tlFamily(namespace) {
  const area = Object.entries(namespaces).find(([, list]) => list.split(' ').includes(namespace))
  assert(area, 'Missing TL namespace ' + namespace)
  return area[0] + '.' + namespace
}

export const services = {
  'messaging.delivery': 'Text Forwarding Media Location Interactive',
  'messaging.interactions': 'ChatActions Queries PinnedMessages',
  'community.management': 'Chats Members Moderation ForumTopics',
  'community.access': 'Invites JoinRequests DefaultRights Verification',
  'platform.lifecycle': 'Updates Session BotProfile Commands ManagedBots',
  'platform.integrations': 'WebApps Widgets Files',
  'accounts.profiles': 'Users Stories',
  'accounts.commerce': 'Business BusinessAssets Gifts',
}

export function serviceArea(name) {
  const entry = Object.entries(services).find(([, list]) => list.split(' ').includes(name))
  assert(entry, 'No service area for ' + name)
  return entry[0]
}

const miniGroups = {
  'interface.buttons': 'BackButton SettingsButton BottomButton BottomButtonType BottomButtonParams ButtonPosition',
  'interface.layout': 'SafeAreaInset ContentSafeAreaInset ThemeParams ColorScheme FullscreenError',
  'interface.prompts': 'PopupParams PopupButton PopupButtonType ScanQrPopupParams',
  'interface.feedback': 'HapticFeedback ImpactStyle NotificationType',
  'device.motion': 'Accelerometer AccelerometerStartParams DeviceOrientation DeviceOrientationStartParams Gyroscope GyroscopeStartParams',
  'device.location': 'LocationData LocationManager',
  'device.biometrics': 'BiometricManager BiometricType BiometricAuthenticateParams BiometricRequestAccessParams',
  'device.storage': 'CloudStorage SecureStorage DeviceStorage',
  'session.launch': 'WebApp WebAppInitData LaunchChatType InlineChatType OpenLinkOptions',
  'session.users': 'WebAppUser WebAppChat ChatType ContactStatus AccessStatus',
  'session.events': 'MiniAppEvent HomeScreenStatus InvoiceStatus',
  'sharing.stories': 'StoryShareParams StoryWidgetLink ShareMessageError',
  'sharing.emoji': 'EmojiStatusParams EmojiStatusError',
  'sharing.files': 'DownloadFileParams DownloadStatus',
  'server': 'Serverless ServerlessError JsonValue'
}

export function miniFamily(name) {
  if (name.startsWith('Gyroscope')) return 'device.motion.gyroscope'
  if (['BottomButtonType', 'ButtonPosition'].includes(name)) return 'interface.buttons.style'
  const entry = Object.entries(miniGroups).find(([, list]) => list.split(' ').includes(name))
  assert(entry, 'No Mini App family for ' + name)
  return entry[0]
}

// Telegram namespaces and service signatures stay stable while larger families
// are split into named folders. Names left at the root are the primary records.
const folders = {
  'tl.auth': { codes: /Code|Recovery/ },
  'tl.contacts': { peers: /Peer|Found/ },
  'tl.bots': { access: /Access|Token|Button/ },
  'tl.stories': { views: /View|Reaction|Count/ },
  'tl.phone': { streams: /Stream|Stars/ },
  'tl.stats': { content: /Story|Message|Poll/ },
  'tl.help': {
    app: /App|Passport|DeepLink/, support: /Terms|Support|Invite/,
    locales: /Countr|Timezone/, appearance: /Color/
  },
  'tl.account': {
    passwords: /Password/, access: /Authorization|Passkey/,
    appearance: /WallPaper|Theme|Emoji/, business: /Business|Bot|Revenue/,
    media: /Ringtone|Music|Auto/
  },
  'tl.payments': {
    'gifts/auctions': /Auction/, 'gifts/upgrades': /Upgrade|CheckCanSend/,
    'gifts/collections': /SavedStar|Resale|Collection|UniqueStar/,
    gifts: /Gift/, revenue: /Revenue|ConnectedStar|SuggestedStar/,
    checkout: /Form|Payment|Receipt|Invoice|RequestedInfo/
  },
  'tl.messages': {
    'media/stickers/discovery': /FoundSticker|FeaturedSticker|RecentSticker/,
    'media/stickers/owned': /MySticker|FavedSticker|ArchivedSticker/,
    'media/stickers': /Sticker/, 'media/emoji': /Emoji|Effects/,
    'media/web': /WebPage|Gifs|Transcribed/,
    'chats/invites': /Invit/, 'chats/dialogs': /Dialog/, chats: /Chat|ForumTopic|PeerSettings/,
    'history/imports': /Import/, 'history/search': /Search|AffectedFound/,
    history: /History|Affected|Views|Discussion/,
    'interactions/inline': /Inline|Bot/, 'interactions/reactions': /Reaction|Votes/,
    interactions: /Score|QuickReplies|Translated|Composed|Sponsored/,
    encrypted: /Encrypted|DhConfig/
  },
  Media: { visual: /Photo|Video|Animation/ },
  Moderation: { bans: /[bB]an/ },
  Invites: { subscriptions: /Subscription/ },
  Chats: { appearance: /Photo|Title|Description|Theme/ },
  ForumTopics: { lifecycle: /close|reopen|delete/, general: /General/ },
  BotProfile: { descriptions: /Description/ },
  Gifts: { purchases: /send|giftPremium/ },
  Business: { profile: /Name|Username|Bio|Photo/ },
  BusinessAssets: { balance: /Star/ }
}

export function folderFor(owner, name) {
  const match = Object.entries(folders[owner] ?? {}).find(([, pattern]) => pattern.test(name))
  return match ? '/' + match[0] : ''
}

// Leave space for a fields directory in domains with five subdomains.
export function scalarDirectory(pkg) {
  return pkg.replace(/^types\.chats\.groups\.(?=calls|channels)/, 'types.chats.groups.communication.')
    .replace(/^types\.commerce\.payments\.(?=partners|withdrawals)/, 'types.commerce.payments.settlement.')
}

// Keep Scala packages stable. Large scalar families use a directory per
// representation, with alphabetical ranges only where a directory overflows.
export function scalarFolders(names, types) {
  const paths = new Map()
  function split(dir, entries) {
    if (entries.length <= 5) {
      for (const name of entries) paths.set(name, dir)
      return
    }
    const groups = Math.min(5, Math.ceil(entries.length / 5))
    const boundary = i => Math.floor(i * entries.length / groups)
    function prefix(name, opposite, neighbor = '') {
      let n = 1
      while (n < name.length && [opposite, neighbor].some(other => other.startsWith(name.slice(0, n)))) n++
      return name.slice(0, n)
    }
    for (let i = 0; i < groups; i++) {
      const start = boundary(i), end = boundary(i + 1)
      const first = prefix(entries[start], entries[end - 1], entries[start - 1])
      const last = prefix(entries[end - 1], entries[start], entries[end])
      split(dir + '/' + first + '-' + last, entries.slice(start, end))
    }
  }
  if (names.length <= 5) split('', names)
  else {
    const kind = name => /Id(?:Int|Long|String)?$/.test(name) ? 'identifiers'
      : ({ Boolean: 'flags', String: 'labels', 'Vector[Byte]': 'binary' })[types.get(name)] ?? 'numbers'
    for (const [dir, entries] of Object.entries(Object.groupBy(names, kind)))
      split('/fields/' + dir, entries)
  }
  return paths
}
