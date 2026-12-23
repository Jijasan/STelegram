// Mutually exclusive fields in the Bot API. A trailing ? denotes metadata
// which may be omitted within a variant. Missing fields are forbidden.
const upper = s => s[0].toUpperCase() + s.slice(1)
const group = (name, cases, fallback, tag) => ({ name, cases, fallback, tag })
const one = (name, keys, fallback) => group(name, {
  ...Object.fromEntries(keys.split(' ').map(key => [upper(key), key])),
  ...(fallback ? { [fallback]: '' } : {})
}, fallback)
const tagged = (cases, tag = '\x60type\x60', fallback) => group('kind', cases, fallback, tag)
const prize = group('prize', { Stars: 'prizeStarCount', Premium: 'premiumSubscriptionMonthCount' })
const location = group('tracking', { Static: '', Live: 'livePeriod heading? proximityAlertRadius?' }, 'Static')
const rights = group('scope', {
  Common: '', Channel: 'canPostMessages? canEditMessages? canManageDirectMessages?',
  Group: 'canPinMessages? canManageTopics? canManageTags?'
}, 'Common')
const emojiStatus = group('emojiStatus', { Unset: '', Custom: 'emojiStatusCustomEmojiId emojiStatusExpirationDate?' }, 'Unset')
const chat = {
  Private: 'firstName? lastName? username?',
  Group: 'title?',
  Supergroup: 'title? username? isForum? isDirectMessages?',
  Channel: 'title? username?'
}
const shared = ' description? inviteLink?'
const publicNames = ' activeUsernames? linkedChatId?'
const fullChat = tagged({
  Private: chat.Private + ' activeUsernames? birthdate? businessIntro? businessLocation? businessOpeningHours?' +
    ' personalChat? bio? hasPrivateForwards? hasRestrictedVoiceAndVideoMessages? rating? firstProfileAudio? tonWalletCard?',
  Group: chat.Group + shared + ' permissions?',
  Supergroup: chat.Supergroup + shared + publicNames + ' permissions? parentChat? joinToSendMessages? joinByRequest?' +
    ' slowModeDelay? unrestrictBoostCount? hasAggressiveAntiSpamEnabled? stickerSetName? customEmojiStickerSetName? location?',
  Channel: chat.Channel + shared + publicNames + ' canSendPaidMedia?'
})
const actions = 'url callbackData webApp loginUrl switchInlineQuery switchInlineQueryCurrentChat switchInlineQueryChosenChat copyText disabled'
const thumbnail = group('thumbnail', {
  Omitted: '', Image: 'thumbnailUrl thumbnailWidth? thumbnailHeight?'
}, 'Omitted')
const membership = group('admission', {
  Direct: '', Limited: 'memberLimit', Approval: '+createsJoinRequest', WithoutApproval: '-createsJoinRequest memberLimit?'
}, 'Direct')
const checkbox = group('checkbox', {
  Absent: '', Unchecked: '+hasCheckbox', Checked: '+hasCheckbox +isChecked'
}, 'Absent')
const address = 'files translation?'
const passport = 'data frontSide selfie? translation?'
const entity = tagged({
  Mention: '', Hashtag: '', Cashtag: '', BotCommand: '', Url: '', Email: '', PhoneNumber: '',
  BankCardNumber: '', TonAddress: '', Bold: '', Italic: '', Underline: '', Strikethrough: '',
  Spoiler: '', Blockquote: '', ExpandableBlockquote: '', Code: '', Pre: 'language?',
  TextLink: 'url', TextMention: 'user', CustomEmoji: 'customEmojiId', DateTime: 'unixTime dateTimeFormat?'
})
const external = group('content', {
  Text: 'linkPreviewOptions?', Animation: 'animation document? hasMediaSpoiler?', Audio: 'audio',
  Document: 'document', LivePhoto: 'livePhoto photo? hasMediaSpoiler?', PaidMedia: 'paidMedia',
  Photo: 'photo hasMediaSpoiler?', Sticker: 'sticker', Story: 'story', Video: 'video hasMediaSpoiler?',
  VideoNote: 'videoNote', Voice: 'voice', Widget: 'widget', Checklist: 'checklist', Contact: 'contact',
  Dice: 'dice', Game: 'game', Giveaway: 'giveaway', GiveawayWinners: 'giveawayWinners',
  Invoice: 'invoice', Location: 'location', Poll: 'poll', Venue: 'venue location?'
})

export const rules = {
  Chat: [tagged(chat)],
  ChatFullInfo: [fullChat, emojiStatus],
  SetUserEmojiStatusRequest: [emojiStatus],
  ChatAdministratorRights: [rights],
  ChatMemberAdministrator: [rights],
  PromoteChatMemberRequest: [rights],
  ChatInviteLink: [
    group('subscription', { Free: '', Paid: 'subscriptionPeriod subscriptionPrice' }, 'Free'),
    group('admission', { Direct: '-createsJoinRequest memberLimit?', Approval: '+createsJoinRequest' })
  ],
  Gift: [
    group('supply', { Unlimited: '', Limited: 'totalCount remainingCount' }, 'Unlimited'),
    group('personalSupply', { Unlimited: '', Limited: 'personalTotalCount personalRemainingCount' }, 'Unlimited')
  ],
  UniqueGiftInfo: [
    tagged({ Upgrade: '', Transfer: '', Resale: 'lastResaleCurrency lastResaleAmount',
      GiftedUpgrade: '', Offer: '', Blockchain: '', Craft: '' }, 'origin'),
    group('ownership', {
      Unspecified: '', Owned: 'ownedGiftId', Transferable: 'ownedGiftId transferStarCount nextTransferDate?'
    }, 'Unspecified')
  ],
  WebhookInfo: [group('lastError', { NoError: '', Failed: 'lastErrorDate lastErrorMessage' }, 'NoError')],
  WidgetQueryWallet: [group('credentials', { Unknown: '', Known: 'publicKey stateInit' }, 'Unknown')],
  WriteAccessAllowed: [group('reason', {
    Unspecified: '', Request: '+fromRequest', WebApp: 'webAppName', AttachmentMenu: '+fromAttachmentMenu', Invitation: 'inviter'
  }, 'Unspecified')],
  Location: [location],
  SendLocationRequest: [location],
  InputLocationMessageContent: [location],
  InlineQueryResultLocation: [location, thumbnail],
  InlineQueryResultContact: [thumbnail],
  InlineQueryResultVenue: [thumbnail],
  InlineQueryResultDocument: [thumbnail],
  InlineQueryResultArticle: [thumbnail],
  InputInvoiceMessageContent: [
    group('photo', { Omitted: '', Image: 'photoUrl photoSize? photoWidth? photoHeight?' }, 'Omitted'),
    group('tips', { Disabled: '', Enabled: 'maxTipAmount suggestedTipAmounts?' }, 'Disabled')
  ],
  KeyboardButtonRequestChat: [group('kind', {
    Channel: '+chatIsChannel', Group: '-chatIsChannel chatIsForum?'
  })],
  MessageEntity: [entity],
  InlineKeyboardButton: [group('action', { ...one('action', actions + ' callbackGame').cases, Pay: '+pay' })],
  RichMessageButton: [one('action', actions)],
  InlineQueryResultsButton: [one('action', 'webApp startParameter')],
  InputRichMessage: [group('content', { Blocks: 'blocks', Html: 'html media?', Markdown: 'markdown media?' })],
  ExternalReplyInfo: [external, group('source', { Unknown: '', Known: 'chat messageId?' }, 'Unknown')],
  CallbackQuery: [
    group('origin', { Chat: 'message', Inline: 'inlineMessageId' }),
    one('payload', 'data gameShortName')
  ],
  WidgetQuery: [group('origin', { Chat: 'chat messageId', Inline: 'inlineMessageId chatType?' })],
  PollMedia: [one('content', 'animation audio document link livePhoto location photo sticker venue video', 'Empty')],
  PollAnswer: [group('voter', { User: 'user', Chat: 'voterChat' })],
  PollOption: [group('origin', {
    Original: '', User: 'addedByUser additionDate', Chat: 'addedByChat additionDate'
  }, 'Original')],
  ChecklistTask: [group('completedBy', { Nobody: '', User: 'completedByUser', Chat: 'completedByChat' }, 'Nobody')],
  MessageReactionUpdated: [group('actor', { User: 'user', Chat: 'actorChat' })],
  ChatMemberUpdated: [group('joinedVia', {
    Unspecified: '', Invite: 'inviteLink', Request: '+viaJoinRequest', Folder: '+viaChatFolderInviteLink'
  }, 'Unspecified')],
  AffiliateInfo: [group('affiliate', { User: 'affiliateUser', Chat: 'affiliateChat' })],
  StarTransaction: [group('direction', { Incoming: 'source', Outgoing: 'receiver' })],
  Giveaway: [prize],
  GiveawayWinners: [prize],
  ChatBoostSourceGiveaway: [group('prize', {
    Pending: '', Winner: 'user', Unclaimed: '+isUnclaimed', Stars: 'prizeStarCount isUnclaimed?'
  }, 'Pending')],
  SuccessfulPayment: [group('recurrence', {
    Single: '', First: '+isRecurring +isFirstRecurring subscriptionExpirationDate?',
    Renewal: '+isRecurring subscriptionExpirationDate?'
  }, 'Single')],
  SuggestedPostPaid: [tagged({ XTR: 'starAmount', TON: 'amount' }, 'currency')],
  TransactionPartnerUser: [tagged({
    InvoicePayment: 'invoicePayload? subscriptionPeriod? affiliate?', PaidMediaPayment: 'paidMedia? paidMediaPayload? affiliate?',
    GiftPurchase: 'gift?', PremiumPurchase: 'premiumSubscriptionDuration?', BusinessAccountTransfer: ''
  }, 'transactionType')],
  EncryptedPassportElement: [tagged({
    PersonalDetails: 'data', Passport: passport, InternalPassport: passport, DriverLicense: passport + ' reverseSide',
    IdentityCard: passport + ' reverseSide', Address: 'data', UtilityBill: address, BankStatement: address,
    RentalAgreement: address, PassportRegistration: address, TemporaryRegistration: address,
    PhoneNumber: 'phoneNumber', Email: 'email'
  })],
  Sticker: [
    tagged({ Regular: 'premiumAnimation?', Mask: 'maskPosition?', CustomEmoji: 'customEmojiId? needsRepainting?' }),
    group('format', { Static: '-isAnimated -isVideo', Animated: '+isAnimated -isVideo', Video: '-isAnimated +isVideo' })
  ],
  InputRichBlockListItem: [checkbox],
  RichBlockListItem: [checkbox],
  LinkPreviewOptions: [group('size', { Default: '', Small: '+preferSmallMedia', Large: '+preferLargeMedia' }, 'Default')],
  ReplyParameters: [
    group('target', { Message: 'messageId chatId?', Ephemeral: 'ephemeralMessageId' }),
    group('quotation', { Omitted: '', Text: 'quote quoteFormat? quotePosition?', Rich: 'quoteRichTexts quotePosition?' }, 'Omitted'),
    one('part', 'checklistTaskId pollOptionId', 'Whole')
  ],
  EphemeralMessageParameters: [group('target', {
    User: 'receiverUserId', Callback: 'callbackQueryId receiverUserId? replaceCallbackQueryMessage?'
  })],
  Poll: [tagged({ Regular: '', Quiz: 'correctOptionIds? explanation? explanationEntities? explanationMedia?' })],
  SendPollRequest: [
    tagged({ Regular: '', Quiz: 'correctOptionIds explanation? explanationFormat? explanationMedia?' }, '\x60type\x60', 'Regular'),
    group('deadline', { Open: '', After: 'openPeriod', At: 'closeDate' }, 'Open')
  ],
  SendGiftRequest: [group('recipient', { User: 'userId', Chat: 'chatId' })],
  CreateChatInviteLinkRequest: [membership],
  EditChatInviteLinkRequest: [membership],
  UnpinChatMessageRequest: [group('target', { Latest: '', Message: 'messageId businessConnectionId?' }, 'Latest')],
  SendMessageDraftRequest: [group('stop', { Hidden: '', Enabled: '+canStop keepOnStop?' }, 'Hidden')]
}
