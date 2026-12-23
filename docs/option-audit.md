# Optional field audit

Baseline [990e09c](https://github.com/Jijasan/STelegram/tree/990e09c4da245644eb8ab52fbe78305adfabb9ad). The first scan found **418 declarations** with two or more direct `Option` parameters. **184 changed**. The audit includes Scala classes, case classes, enum cases, test sources and private codec records across all four modules. Polling had no matches.

| Area | Reviewed | Changed | Now below two |
| --- | ---: | ---: | ---: |
| [Bot API objects](#bot-api-objects) | 144 | 76 | 32 |
| [Method requests](#method-requests) | 60 | 34 | 6 |
| [TL constructors](#tl-constructors) | 204 | 72 | 27 |
| [Mini Apps](#mini-apps) | 10 | 2 | 1 |
| Total | 418 | 184 | 66 |

Run `node tools/options/inventory.mjs` to print the current list with fields. The tables below preserve the original inventory. Counts measure direct constructor parameters. Moving optional metadata inside a variant changes the parent count without removing the metadata.

## Decisions

- One action, sender, content source, payment direction or deadline becomes one enum. Dependent payloads live with their discriminator. Independent permissions, appearance settings and partial updates stay optional. See the [Bot API](https://core.telegram.org/bots/api), including [button actions](https://core.telegram.org/bots/api#inlinekeyboardbutton), [callback queries](https://core.telegram.org/bots/api#callbackquery), [polls](https://core.telegram.org/bots/api#sendpoll) and [wallet credentials](https://core.telegram.org/bots/api#widgetquerywallet).
- Private Circe records preserve flat snake_case keys. Decoders reject contradictory combinations. Telegram can send an animation with a document, a live photo with a photo, or a venue with a location. The external reply decoder preserves each pair. The [Bot API server implementation](https://github.com/tdlib/telegram-bot-api/blob/master/telegram-bot-api/Client.cpp) also distinguishes a known chat from a known message ID.
- Send requests can be built before chat and reply syntax supply their destination. The HTTP interpreter checks for missing recipients before sending. Telegram permits [callback-only ephemeral replies](https://core.telegram.org/bots/api#ephemeralmessageparameters) without a chat ID.
- The [TL schema](https://core.telegram.org/schema?layer=225) and [conditional field rules](https://core.telegram.org/mtproto/TL-combinators#conditional-fields) determine which fields share a presence bit. All 74 repeated flags now have one state each. Other documented choices include [poll deadlines](https://core.telegram.org/constructor/poll), [reply targets](https://core.telegram.org/constructor/inputReplyToMessage) and [giveaway prizes](https://core.telegram.org/constructor/messageMediaGiveaway). Distinct flags remain separately representable unless a further constraint was established.
- [Popup button labels](https://core.telegram.org/bots/webapps#popupbutton) and [launch-specific chat data](https://core.telegram.org/bots/webapps#webappinitdata) depend on the Mini App context.
- Two more declarations below the original threshold changed. `InputChecklistTask` combines parse mode and text entities. `AttachMenuBot.AttachMenuBot` combines a boolean marker and its payload.

## Deferred constraints

The following 12 declarations retain their original fields. Five others have grouped fields and still have a possible constraint to investigate. The source links point to the current definitions.

| Declaration | Status | Reason |
| --- | --- | --- |
| [`GiftInfo`](../bot/src/main/scala/stelegram/bot/commerce/gifts/GiftInfo.scala) | Skipped | Prepaid upgrades, separate upgrades and the unique number use separate presence checks. |
| [`OwnedGiftRegular`](../bot/src/main/scala/stelegram/bot/commerce/gifts/owned/OwnedGiftRegular.scala) | Skipped | Upgrade, refund, conversion and visibility fields are reported independently. No exhaustive lifecycle is specified. |
| [`OwnedGiftUnique`](../bot/src/main/scala/stelegram/bot/commerce/gifts/owned/OwnedGiftUnique.scala) | Skipped | Transfer eligibility, cost and next date can arrive independently. Zero cost may be omitted. |
| [`UniqueGift`](../bot/src/main/scala/stelegram/bot/commerce/gifts/unique/UniqueGift.scala) | Skipped | Premium, burned and blockchain flags describe different properties. No complete compatibility table is published. |
| [`ResponseParameters`](../bot/src/main/scala/stelegram/bot/platform/updates/ResponseParameters.scala) | Skipped | Migration and retry hints usually belong to different errors. The Bot API does not require exclusive keys. |
| [`SavedStarGift.SavedStarGift`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/owned/SavedStarGift.scala) | Skipped | Sale, transfer, upgrade and export eligibility overlap. The flag schema alone cannot determine a single lifecycle. |
| [`InputMedia.InputMediaGeoLive`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | Skipped | Stopped and partial live edits depend on the previous message. The schema does not require a new period on every edit. |
| [`MessageAction.MessageActionPaymentSentMe`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | Skipped | The relationship between initial and recurring flags and the optional expiry is not specified for every historical payment. |
| [`MessageAction.MessageActionPaymentSent`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | Skipped | The layer uses separate renewal and first-payment flags. An expiry is optional. |
| [`MessageMedia.MessageMediaDocument`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | Skipped | Alternative encodings, round video, covers and timers depend on the document and its attributes. |
| [`BotCallbackAnswer.BotCallbackAnswer`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/interactions/inline/BotCallbackAnswer.scala) | Skipped | The TL response allows separate alert, URL and message bits. It does not impose an exclusive choice. |
| [`PromoData.PromoData`](../bot/src/main/scala/stelegram/tl/namespaces/system/help/PromoData.scala) | Skipped | Proxy, announcement and pending-suggestion fields have different bits. Coexistence is unspecified. |
| [`StarsTransaction.StarsTransaction`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/stars/StarsTransaction.scala) | Partial | Remaining transaction details depend on the peer and payment source. Shared payment and referral flags are already grouped. |
| [`InputMedia.InputMediaPoll`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | Partial | Quiz answers depend on the nested poll and the operation. Only the paired explanation fields are grouped. |
| [`PollResults.PollResults`](../bot/src/main/scala/stelegram/tl/core/messaging/content/polls/answers/PollResults.scala) | Partial | Correctness and explanation visibility depend on the parent poll, closure and viewer. The explanation flag is grouped. |
| [`MessageAction.MessageActionStarGift`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | Partial | The upgrade and saved-gift pairs are grouped. Other transfer, resale and upgrade fields depend on gift history. |
| [`MessageAction.MessageActionStarGiftUnique`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | Partial | Saved identifiers are grouped. Remaining resale, transfer and export details depend on gift history. |

## Original inventory

The last column names each replacement enum or explains why the original options remain. The field column lists every original optional parameter. See [the generator rules](../tools/options/rules.mjs), [wire projections](../tools/options/project.mjs) and [TL groups](../tools/options/tl.mjs).

### Bot API objects

| Declaration | Before → after | Original optional fields | Decision |
| --- | ---: | --- | --- |
| [`ChatFullInfo`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | 49 → 16 | title, username, firstName, lastName, isForum, isDirectMessages, photo, birthdate, businessIntro, businessLocation, businessOpeningHours, personalChat, parentChat, availableReactions, backgroundCustomEmojiId, profileAccentColorId, profileBackgroundCustomEmojiId, emojiStatusCustomEmojiId, emojiStatusExpirationDate, bio, hasPrivateForwards, hasRestrictedVoiceAndVideoMessages, joinToSendMessages, joinByRequest, description, inviteLink, pinnedMessage, permissions, canSendPaidMedia, slowModeDelay, unrestrictBoostCount, messageAutoDeleteTime, hasAggressiveAntiSpamEnabled, hasHiddenMembers, hasProtectedContent, hasVisibleHistory, stickerSetName, canSetStickerSet, customEmojiStickerSetName, linkedChatId, location, rating, firstProfileAudio, uniqueGiftColors, paidMessageStarCount, guardBot, community, tonWalletCard, shareTheme | `Kind`, `EmojiStatus` |
| [`TelegramMessage`](../bot/src/main/scala/stelegram/bot/messaging/messages/TelegramMessage.scala) | 33 → 32 | messageThreadId, directMessagesTopic, from, senderChat, senderBoostCount, senderBusinessBot, senderTag, receiverUser, ephemeralMessageId, guestQueryId, businessConnectionId, forwardOrigin, isTopicMessage, isAutomaticForward, replyToMessage, externalReply, quote, replyToStory, replyToChecklistTaskId, replyToPollOptionId, viaBot, guestBotCallerUser, guestBotCallerChat, editDate, hasProtectedContent, isFromOffline, isPaidPost, mediaGroupId, authorSignature, paidStarCount, suggestedPostInfo, effectId, replyMarkup | The content decoder handles mediaGroupId. Other private wire fields preserve presence before validation. |
| [`ChatFullInfo.Profile`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | 27 → 27 | title, username, firstName, lastName, isForum, isDirectMessages, photo, birthdate, businessIntro, businessLocation, businessOpeningHours, personalChat, parentChat, availableReactions, backgroundCustomEmojiId, profileAccentColorId, profileBackgroundCustomEmojiId, emojiStatusCustomEmojiId, emojiStatusExpirationDate, bio, hasPrivateForwards, hasRestrictedVoiceAndVideoMessages, joinToSendMessages, joinByRequest, description, inviteLink, pinnedMessage | Private codec fields preserve presence before validation. |
| [`ExternalReplyInfo`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ExternalReplyInfo.scala) | 25 → 0 | chat, messageId, linkPreviewOptions, animation, audio, document, livePhoto, paidMedia, sticker, story, video, videoNote, voice, widget, hasMediaSpoiler, checklist, contact, dice, game, giveaway, giveawayWinners, invoice, location, poll, venue | `Content`, `Source` |
| [`ChatFullInfo.Settings`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | 22 → 22 | permissions, canSendPaidMedia, slowModeDelay, unrestrictBoostCount, messageAutoDeleteTime, hasAggressiveAntiSpamEnabled, hasHiddenMembers, hasProtectedContent, hasVisibleHistory, stickerSetName, canSetStickerSet, customEmojiStickerSetName, linkedChatId, location, rating, firstProfileAudio, uniqueGiftColors, paidMessageStarCount, guardBot, community, tonWalletCard, shareTheme | Private codec fields preserve presence before validation. |
| [`ChatPermissions`](../bot/src/main/scala/stelegram/bot/chats/members/permissions/ChatPermissions.scala) | 16 → 16 | canSendMessages, canSendAudios, canSendDocuments, canSendPhotos, canSendVideos, canSendVideoNotes, canSendVoiceNotes, canSendPolls, canSendOtherMessages, canAddWebPagePreviews, canReactToMessages, canEditTag, canChangeInfo, canInviteUsers, canPinMessages, canManageTopics | Each permission is a separate capability. |
| [`BusinessBotRights`](../bot/src/main/scala/stelegram/bot/commerce/business/BusinessBotRights.scala) | 14 → 14 | canReply, canReadMessages, canDeleteSentMessages, canDeleteAllMessages, canEditName, canEditBio, canEditProfilePhoto, canEditUsername, canChangeGiftSettings, canViewGiftsAndStars, canConvertGiftsToStars, canTransferAndUpgradeGifts, canTransferStars, canManageStories | Each permission is a separate capability. |
| [`InputInvoiceMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputInvoiceMessageContent.scala) | 14 → 9 | providerToken, maxTipAmount, providerData, photoUrl, photoSize, photoWidth, photoHeight, needName, needPhoneNumber, needEmail, needShippingAddress, sendPhoneNumberToProvider, sendEmailToProvider, isFlexible | `Photo`, `Tips` |
| [`InlineKeyboardButton`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/inline/InlineKeyboardButton.scala) | 13 → 2 | iconCustomEmojiId, style, url, callbackData, webApp, loginUrl, switchInlineQuery, switchInlineQueryCurrentChat, switchInlineQueryChosenChat, copyText, callbackGame, pay, disabled | `Action` |
| [`MessageContent`](../bot/src/main/scala/stelegram/bot/messaging/messages/MessageContent.scala) | 13 → 4 | from, senderChat, senderBoostCount, senderTag, guestQueryId, viaBot, editDate, mediaGroupId, authorSignature, paidStarCount, suggestedPostInfo, effectId, replyMarkup | Source, Sender, Guest and Album. Only viaBot, editDate, paidStarCount and replyMarkup remain independent. See [message context](models.md#message-context). |
| [`InputMediaVideo`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaVideo.scala) | 11 → 8 | thumbnail, cover, startTimestamp, caption, parseMode, showCaptionAboveMedia, width, height, duration, supportsStreaming, hasSpoiler | `InputCaption` |
| [`OwnedGiftRegular`](../bot/src/main/scala/stelegram/bot/commerce/gifts/owned/OwnedGiftRegular.scala) | 11 → 11 | ownedGiftId, senderUser, text, isPrivate, isSaved, canBeUpgraded, wasRefunded, convertStarCount, prepaidUpgradeStarCount, isUpgradeSeparate, uniqueGiftNumber | Skipped, see above. |
| [`Gift`](../bot/src/main/scala/stelegram/bot/commerce/gifts/Gift.scala) | 10 → 6 | upgradeStarCount, isPremium, hasColors, totalCount, remainingCount, personalTotalCount, personalRemainingCount, background, uniqueGiftVariantCount, publisherChat | `Supply`, `PersonalSupply` |
| [`InlineQueryResultGif`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultGif.scala) | 10 → 7 | gifWidth, gifHeight, gifDuration, thumbnailMimeType, title, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InlineQueryResultMpeg4Gif`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultMpeg4Gif.scala) | 10 → 7 | mpeg4Width, mpeg4Height, mpeg4Duration, thumbnailMimeType, title, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`RichMessageButton`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/messages/RichMessageButton.scala) | 10 → 1 | style, url, callbackData, webApp, loginUrl, switchInlineQuery, switchInlineQueryCurrentChat, switchInlineQueryChosenChat, copyText, disabled | `Action` |
| [`InlineQueryResultLocation`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultLocation.scala) | 9 → 3 | horizontalAccuracy, livePeriod, heading, proximityAlertRadius, replyMarkup, inputMessageContent, thumbnailUrl, thumbnailWidth, thumbnailHeight | `Tracking`, `Thumbnail` |
| [`InlineQueryResultPhoto`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultPhoto.scala) | 9 → 6 | photoWidth, photoHeight, title, description, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InlineQueryResultVenue`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultVenue.scala) | 9 → 6 | foursquareId, foursquareType, googlePlaceId, googlePlaceType, replyMarkup, inputMessageContent, thumbnailUrl, thumbnailWidth, thumbnailHeight | `Thumbnail` |
| [`InlineQueryResultVideo`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultVideo.scala) | 9 → 6 | caption, parseMode, showCaptionAboveMedia, videoWidth, videoHeight, videoDuration, description, replyMarkup, inputMessageContent | `InputCaption` |
| [`InputWidgetMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputWidgetMessageContent.scala) | 9 → 6 | width, height, publicData, chatData, caption, parseMode, showCaptionAboveMedia, allowQueries, isShared | `InputCaption` |
| [`KeyboardButton.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/KeyboardButton.scala) | 9 → 9 | iconCustomEmojiId, style, requestUsers, requestChat, requestManagedBot, requestContact, requestLocation, requestPoll, webApp | Private codec fields preserve presence before validation. |
| [`KeyboardButtonRequestChat`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/requests/KeyboardButtonRequestChat.scala) | 9 → 8 | chatIsForum, chatHasUsername, chatIsCreated, userAdministratorRights, botAdministratorRights, botIsMember, requestTitle, requestUsername, requestPhoto | `Kind` |
| [`PollMedia`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/media/PollMedia.scala) | 9 → 0 | animation, audio, document, link, livePhoto, location, sticker, venue, video | `Content` |
| [`ReplyParameters`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ReplyParameters.scala) | 9 → 1 | messageId, chatId, ephemeralMessageId, allowSendingWithoutReply, quote, quoteParseMode, quotePosition, checklistTaskId, pollOptionId | `Target`, `Quotation`, `Part`, `TextFormat` |
| [`GiftInfo`](../bot/src/main/scala/stelegram/bot/commerce/gifts/GiftInfo.scala) | 8 → 8 | ownedGiftId, convertStarCount, prepaidUpgradeStarCount, isUpgradeSeparate, canBeUpgraded, text, isPrivate, uniqueGiftNumber | Skipped, see above. |
| [`InlineQueryResultDocument`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultDocument.scala) | 8 → 4 | caption, parseMode, description, replyMarkup, inputMessageContent, thumbnailUrl, thumbnailWidth, thumbnailHeight | `Thumbnail`, `TextFormat` |
| [`InputMediaAnimation`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaAnimation.scala) | 8 → 5 | thumbnail, caption, parseMode, showCaptionAboveMedia, width, height, duration, hasSpoiler | `InputCaption` |
| [`Sticker`](../bot/src/main/scala/stelegram/bot/media/assets/stickers/Sticker.scala) | 8 → 4 | thumbnail, emoji, setName, premiumAnimation, maskPosition, customEmojiId, needsRepainting, fileSize | `Kind`, `Format` |
| [`ChatMemberAdministrator`](../bot/src/main/scala/stelegram/bot/chats/members/roles/ChatMemberAdministrator.scala) | 7 → 1 | canPostMessages, canEditMessages, canPinMessages, canManageTopics, canManageDirectMessages, canManageTags, customTitle | `Scope` |
| [`GiveawayWinners`](../bot/src/main/scala/stelegram/bot/commerce/promotions/GiveawayWinners.scala) | 7 → 5 | additionalChatCount, prizeStarCount, premiumSubscriptionMonthCount, unclaimedPrizeCount, onlyNewMembers, wasRefunded, prizeDescription | `Prize` |
| [`InlineQueryResultCachedPhoto`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedPhoto.scala) | 7 → 4 | title, description, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InlineQueryResultContact`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultContact.scala) | 7 → 4 | lastName, vcard, replyMarkup, inputMessageContent, thumbnailUrl, thumbnailWidth, thumbnailHeight | `Thumbnail` |
| [`InputPaidMediaVideo`](../bot/src/main/scala/stelegram/bot/media/inputs/paid/InputPaidMediaVideo.scala) | 7 → 7 | thumbnail, cover, startTimestamp, width, height, duration, supportsStreaming | Independent file, playback and presentation metadata. |
| [`Poll`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/Poll.scala) | 7 → 4 | correctOptionIds, explanation, explanationMedia, openPeriod, closeDate, description, media | `Kind` |
| [`UniqueGiftInfo`](../bot/src/main/scala/stelegram/bot/commerce/gifts/unique/UniqueGiftInfo.scala) | 7 → 2 | text, isPrivate, lastResaleCurrency, lastResaleAmount, ownedGiftId, transferStarCount, nextTransferDate | `Kind`, `Ownership` |
| [`Audio`](../bot/src/main/scala/stelegram/bot/media/assets/recordings/audio/Audio.scala) | 6 → 6 | performer, title, fileName, mimeType, fileSize, thumbnail | Independent file, playback and presentation metadata. |
| [`Chat`](../bot/src/main/scala/stelegram/bot/chats/groups/Chat.scala) | 6 → 0 | title, username, firstName, lastName, isForum, isDirectMessages | `Kind` |
| [`ChatAdministratorRights`](../bot/src/main/scala/stelegram/bot/chats/members/permissions/ChatAdministratorRights.scala) | 6 → 0 | canPostMessages, canEditMessages, canPinMessages, canManageTopics, canManageDirectMessages, canManageTags | `Scope` |
| [`ChatInviteLink`](../bot/src/main/scala/stelegram/bot/chats/members/invitations/ChatInviteLink.scala) | 6 → 3 | name, expireDate, memberLimit, pendingJoinRequestCount, subscriptionPeriod, subscriptionPrice | `Subscription`, `Admission` |
| [`EncryptedPassportElement`](../bot/src/main/scala/stelegram/bot/platform/identity/passport/EncryptedPassportElement.scala) | 6 → 0 | data, phoneNumber, email, frontSide, reverseSide, selfie | `Kind` |
| [`InlineQueryResultArticle`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/InlineQueryResultArticle.scala) | 6 → 3 | replyMarkup, url, description, thumbnailUrl, thumbnailWidth, thumbnailHeight | `Thumbnail` |
| [`InlineQueryResultAudio`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultAudio.scala) | 6 → 5 | caption, parseMode, performer, audioDuration, replyMarkup, inputMessageContent | `TextFormat` |
| [`InlineQueryResultCachedGif`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedGif.scala) | 6 → 3 | title, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InlineQueryResultCachedMpeg4Gif`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedMpeg4Gif.scala) | 6 → 3 | title, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InlineQueryResultCachedVideo`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedVideo.scala) | 6 → 3 | description, caption, parseMode, showCaptionAboveMedia, replyMarkup, inputMessageContent | `InputCaption` |
| [`InputMediaAudio`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaAudio.scala) | 6 → 5 | thumbnail, caption, parseMode, duration, performer, title | `TextFormat` |
| [`KeyboardButtonRequestUsers`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/requests/KeyboardButtonRequestUsers.scala) | 6 → 6 | userIsBot, userIsPremium, maxQuantity, requestName, requestUsername, requestPhoto | Independent selection filters and requested attributes. |
| [`MessageEntity`](../bot/src/main/scala/stelegram/bot/messaging/messages/entities/MessageEntity.scala) | 6 → 0 | url, user, language, customEmojiId, unixTime, dateTimeFormat | `Kind` |
| [`OwnedGiftUnique`](../bot/src/main/scala/stelegram/bot/commerce/gifts/owned/OwnedGiftUnique.scala) | 6 → 6 | ownedGiftId, senderUser, isSaved, canBeTransferred, transferStarCount, nextTransferDate | Skipped, see above. |
| [`ReplyKeyboardMarkup`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/ReplyKeyboardMarkup.scala) | 6 → 6 | isPersistent, resizeKeyboard, oneTimeKeyboard, inputFieldPlaceholder, selective, forceReply | Independent labels, appearance, behavior or audience. Action is already constrained where applicable. |
| [`TransactionPartnerUser`](../bot/src/main/scala/stelegram/bot/commerce/payments/partners/TransactionPartnerUser.scala) | 6 → 0 | affiliate, invoicePayload, subscriptionPeriod, paidMediaPayload, gift, premiumSubscriptionDuration | `Kind` |
| [`WebhookInfo`](../bot/src/main/scala/stelegram/bot/platform/updates/WebhookInfo.scala) | 6 → 4 | ipAddress, lastErrorDate, lastErrorMessage, lastSynchronizationErrorDate, maxConnections, allowedUpdates | `LastError` |
| [`Giveaway`](../bot/src/main/scala/stelegram/bot/commerce/promotions/Giveaway.scala) | 5 → 3 | onlyNewMembers, hasPublicWinners, prizeDescription, prizeStarCount, premiumSubscriptionMonthCount | `Prize` |
| [`InlineQueryResultCachedDocument`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedDocument.scala) | 5 → 4 | description, caption, parseMode, replyMarkup, inputMessageContent | `TextFormat` |
| [`InlineQueryResultVoice`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultVoice.scala) | 5 → 4 | caption, parseMode, voiceDuration, replyMarkup, inputMessageContent | `TextFormat` |
| [`InputRichMessage`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/messages/InputRichMessage.scala) | 5 → 2 | blocks, html, markdown, isRtl, skipEntityDetection | `Content` |
| [`LinkPreviewOptions`](../bot/src/main/scala/stelegram/bot/messaging/messages/entities/LinkPreviewOptions.scala) | 5 → 3 | isDisabled, url, preferSmallMedia, preferLargeMedia, showAboveText | `Size` |
| [`SuccessfulPayment`](../bot/src/main/scala/stelegram/bot/commerce/payments/SuccessfulPayment.scala) | 5 → 2 | subscriptionExpirationDate, isRecurring, isFirstRecurring, shippingOptionId, orderInfo | `Recurrence` |
| [`SwitchInlineQueryChosenChat`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/queries/SwitchInlineQueryChosenChat.scala) | 5 → 5 | query, allowUserChats, allowBotChats, allowGroupChats, allowChannelChats | Several chat categories can be enabled. |
| [`UniqueGift`](../bot/src/main/scala/stelegram/bot/commerce/gifts/unique/UniqueGift.scala) | 5 → 5 | isPremium, isBurned, isFromBlockchain, colors, publisherChat | Skipped, see above. |
| [`User`](../bot/src/main/scala/stelegram/bot/platform/identity/users/User.scala) | 5 → 5 | lastName, username, languageCode, isPremium, addedToAttachmentMenu | Identity metadata depends on permissions and availability. |
| [`Video`](../bot/src/main/scala/stelegram/bot/media/assets/recordings/video/Video.scala) | 5 → 5 | thumbnail, startTimestamp, fileName, mimeType, fileSize | Independent file, playback and presentation metadata. |
| [`Widget`](../bot/src/main/scala/stelegram/bot/platform/apps/widgets/Widget.scala) | 5 → 5 | id, width, height, publicData, chatData | Optional dimensions and shared or chat data can coexist. |
| [`WidgetQuery`](../bot/src/main/scala/stelegram/bot/platform/apps/widgets/WidgetQuery.scala) | 5 → 1 | chat, messageId, inlineMessageId, chatType, widgetId | `Origin` |
| [`Animation`](../bot/src/main/scala/stelegram/bot/media/assets/recordings/video/Animation.scala) | 4 → 4 | thumbnail, fileName, mimeType, fileSize | Independent file, playback and presentation metadata. |
| [`CallbackQuery`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/queries/CallbackQuery.scala) | 4 → 0 | message, inlineMessageId, data, gameShortName | `Origin`, `Payload` |
| [`Document`](../bot/src/main/scala/stelegram/bot/media/assets/files/documents/Document.scala) | 4 → 4 | thumbnail, fileName, mimeType, fileSize | Independent file, playback and presentation metadata. |
| [`InlineQueryResultCachedAudio`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedAudio.scala) | 4 → 3 | caption, parseMode, replyMarkup, inputMessageContent | `TextFormat` |
| [`InlineQueryResultCachedVoice`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedVoice.scala) | 4 → 3 | caption, parseMode, replyMarkup, inputMessageContent | `TextFormat` |
| [`InputLocationMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/places/InputLocationMessageContent.scala) | 4 → 1 | horizontalAccuracy, livePeriod, heading, proximityAlertRadius | `Tracking` |
| [`InputMediaDocument`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaDocument.scala) | 4 → 3 | thumbnail, caption, parseMode, disableContentTypeDetection | `TextFormat` |
| [`InputMediaLivePhoto`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaLivePhoto.scala) | 4 → 1 | caption, parseMode, showCaptionAboveMedia, hasSpoiler | `InputCaption` |
| [`InputMediaPhoto`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaPhoto.scala) | 4 → 1 | caption, parseMode, showCaptionAboveMedia, hasSpoiler | `InputCaption` |
| [`InputMediaVenue`](../bot/src/main/scala/stelegram/bot/media/inputs/places/InputMediaVenue.scala) | 4 → 4 | foursquareId, foursquareType, googlePlaceId, googlePlaceType | The two place providers and their metadata are independent. |
| [`InputRichBlockListItem`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/input/structures/InputRichBlockListItem.scala) | 4 → 2 | hasCheckbox, isChecked, value, type | `Checkbox` |
| [`InputRichBlockMap`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/input/layouts/InputRichBlockMap.scala) | 4 → 4 | zoom, width, height, caption | Independent content, style and layout controls. |
| [`InputRichBlockTable`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/input/structures/InputRichBlockTable.scala) | 4 → 4 | isBordered, isStriped, isCompact, caption | Independent content, style and layout controls. |
| [`InputSharedWidgetMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputSharedWidgetMessageContent.scala) | 4 → 1 | chatData, caption, parseMode, showCaptionAboveMedia | `InputCaption` |
| [`InputVenueMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/places/InputVenueMessageContent.scala) | 4 → 4 | foursquareId, foursquareType, googlePlaceId, googlePlaceType | The two place providers and their metadata are independent. |
| [`Location`](../bot/src/main/scala/stelegram/bot/media/places/Location.scala) | 4 → 1 | horizontalAccuracy, livePeriod, heading, proximityAlertRadius | `Tracking` |
| [`OrderInfo`](../bot/src/main/scala/stelegram/bot/commerce/payments/shipping/OrderInfo.scala) | 4 → 4 | name, phoneNumber, email, shippingAddress | Contact and shipping details can coexist. |
| [`PollOption`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/options/PollOption.scala) | 4 → 1 | media, addedByUser, addedByChat, additionDate | `Origin` |
| [`RichBlockListItem`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/structures/RichBlockListItem.scala) | 4 → 2 | hasCheckbox, isChecked, value, type | `Checkbox` |
| [`RichBlockTable`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/structures/RichBlockTable.scala) | 4 → 4 | isBordered, isStriped, isCompact, caption | Independent content, style and layout controls. |
| [`RichBlockTableCell`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/structures/RichBlockTableCell.scala) | 4 → 4 | text, isHeader, colspan, rowspan | Independent content, style and layout controls. |
| [`Venue`](../bot/src/main/scala/stelegram/bot/media/places/Venue.scala) | 4 → 4 | foursquareId, foursquareType, googlePlaceId, googlePlaceType | The two place providers and their metadata are independent. |
| [`WriteAccessAllowed`](../bot/src/main/scala/stelegram/bot/messaging/events/WriteAccessAllowed.scala) | 4 → 0 | fromRequest, webAppName, fromAttachmentMenu, inviter | `Reason` |
| [`AffiliateInfo`](../bot/src/main/scala/stelegram/bot/commerce/payments/stars/referrals/AffiliateInfo.scala) | 3 → 1 | affiliateUser, affiliateChat, nanostarAmount | `Affiliate` |
| [`BusinessIntro`](../bot/src/main/scala/stelegram/bot/commerce/business/links/BusinessIntro.scala) | 3 → 3 | title, message, sticker | Optional descriptive fields can coexist. |
| [`ChatBoostSourceGiveaway`](../bot/src/main/scala/stelegram/bot/chats/boosts/sources/ChatBoostSourceGiveaway.scala) | 3 → 0 | user, prizeStarCount, isUnclaimed | `Prize` |
| [`ChatJoinRequest`](../bot/src/main/scala/stelegram/bot/chats/members/invitations/ChatJoinRequest.scala) | 3 → 3 | bio, inviteLink, queryId | Independent membership metadata. |
| [`ChatMemberUpdated`](../bot/src/main/scala/stelegram/bot/chats/members/ChatMemberUpdated.scala) | 3 → 0 | inviteLink, viaJoinRequest, viaChatFolderInviteLink | `JoinedVia` |
| [`ChecklistTask`](../bot/src/main/scala/stelegram/bot/messaging/content/tasks/ChecklistTask.scala) | 3 → 1 | completedByUser, completedByChat, completionDate | `CompletedBy` |
| [`Contact`](../bot/src/main/scala/stelegram/bot/platform/identity/users/contacts/Contact.scala) | 3 → 3 | lastName, userId, vcard | Optional descriptive fields can coexist. |
| [`EphemeralMessageParameters`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/EphemeralMessageParameters.scala) | 3 → 0 | receiverUserId, callbackQueryId, replaceCallbackQueryMessage | `Target` |
| [`GiveawayCompleted`](../bot/src/main/scala/stelegram/bot/commerce/promotions/GiveawayCompleted.scala) | 3 → 3 | unclaimedPrizeCount, giveawayMessage, isStarGiveaway | Counts, source and prize metadata can coexist. |
| [`InputChecklist`](../bot/src/main/scala/stelegram/bot/messaging/content/tasks/InputChecklist.scala) | 3 → 2 | parseMode, othersCanAddTasks, othersCanMarkTasksAsDone | `TextFormat` |
| [`InputMediaVoiceNote`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaVoiceNote.scala) | 3 → 2 | caption, parseMode, duration | `TextFormat` |
| [`InputStoryContentVideo`](../bot/src/main/scala/stelegram/bot/media/stories/InputStoryContentVideo.scala) | 3 → 3 | duration, coverFrameTimestamp, isAnimation | Independent playback options. |
| [`LocationAddress`](../bot/src/main/scala/stelegram/bot/media/places/LocationAddress.scala) | 3 → 3 | state, city, street | Independent address components or sensor readings. |
| [`LoginUrl`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/inline/LoginUrl.scala) | 3 → 3 | forwardText, botUsername, requestWriteAccess | Independent labels, appearance, behavior or audience. Action is already constrained where applicable. |
| [`PaidMediaPreview`](../bot/src/main/scala/stelegram/bot/media/assets/paid/PaidMediaPreview.scala) | 3 → 3 | width, height, duration | Independent file, playback and presentation metadata. |
| [`SharedUser`](../bot/src/main/scala/stelegram/bot/chats/groups/community/shared/SharedUser.scala) | 3 → 3 | firstName, lastName, username | Identity metadata depends on permissions and availability. |
| [`StarTransaction`](../bot/src/main/scala/stelegram/bot/commerce/payments/stars/StarTransaction.scala) | 3 → 1 | nanostarAmount, source, receiver | `Direction` |
| [`SuggestedPostPaid`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/payments/SuggestedPostPaid.scala) | 3 → 1 | suggestedPostMessage, amount, starAmount | `Kind` |
| [`BackgroundTypePattern`](../bot/src/main/scala/stelegram/bot/chats/appearance/backgrounds/BackgroundTypePattern.scala) | 2 → 2 | isInverted, isMoving | Independent display flags. |
| [`BackgroundTypeWallpaper`](../bot/src/main/scala/stelegram/bot/chats/appearance/backgrounds/BackgroundTypeWallpaper.scala) | 2 → 2 | isBlurred, isMoving | Independent display flags. |
| [`BotFullInfo`](../bot/src/main/scala/stelegram/bot/platform/bots/BotFullInfo.scala) | 2 → 2 | username, inlineQueryPlaceholder | Identity metadata depends on permissions and availability. |
| [`ChatMemberMember`](../bot/src/main/scala/stelegram/bot/chats/members/roles/ChatMemberMember.scala) | 2 → 2 | tag, untilDate | Independent membership metadata. |
| [`ChatShared`](../bot/src/main/scala/stelegram/bot/chats/groups/community/shared/ChatShared.scala) | 2 → 2 | title, username | Identity metadata depends on permissions and availability. |
| [`Checklist`](../bot/src/main/scala/stelegram/bot/messaging/content/tasks/Checklist.scala) | 2 → 2 | othersCanAddTasks, othersCanMarkTasksAsDone | Independent collaboration permissions. |
| [`ChosenInlineResult`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/queries/ChosenInlineResult.scala) | 2 → 2 | location, inlineMessageId | Optional inline result and chat metadata. |
| [`File`](../bot/src/main/scala/stelegram/bot/media/assets/files/File.scala) | 2 → 2 | fileSize, filePath | Independent file, playback and presentation metadata. |
| [`ForceReply`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/ForceReply.scala) | 2 → 2 | inputFieldPlaceholder, selective | Independent labels, appearance, behavior or audience. Action is already constrained where applicable. |
| [`ForumTopic`](../bot/src/main/scala/stelegram/bot/chats/forums/ForumTopic.scala) | 2 → 2 | iconCustomEmojiId, isNameImplicit | Topic attributes and patches can coexist. |
| [`ForumTopicCreated`](../bot/src/main/scala/stelegram/bot/chats/forums/ForumTopicCreated.scala) | 2 → 2 | iconCustomEmojiId, isNameImplicit | Topic attributes and patches can coexist. |
| [`ForumTopicEdited`](../bot/src/main/scala/stelegram/bot/chats/forums/ForumTopicEdited.scala) | 2 → 2 | name, iconCustomEmojiId | Topic attributes and patches can coexist. |
| [`Game`](../bot/src/main/scala/stelegram/bot/media/entertainment/games/Game.scala) | 2 → 2 | text, animation | Description and animation may coexist. |
| [`InlineQuery`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/queries/InlineQuery.scala) | 2 → 2 | chatType, location | Optional inline result and chat metadata. |
| [`InlineQueryResultCachedSticker`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedSticker.scala) | 2 → 2 | replyMarkup, inputMessageContent | Optional inline result and chat metadata. |
| [`InlineQueryResultsButton`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/InlineQueryResultsButton.scala) | 2 → 0 | webApp, startParameter | `Action` |
| [`InputContactMessageContent`](../bot/src/main/scala/stelegram/bot/platform/identity/users/contacts/imports/InputContactMessageContent.scala) | 2 → 2 | lastName, vcard | Optional descriptive fields can coexist. |
| [`InputPollOption`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/options/InputPollOption.scala) | 2 → 1 | textParseMode, media | `TextFormat` |
| [`InputTextMessageContent`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputTextMessageContent.scala) | 2 → 1 | parseMode, linkPreviewOptions | `TextFormat` |
| [`KeyboardButton`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/KeyboardButton.scala) | 2 → 2 | iconCustomEmojiId, style | Independent labels, appearance, behavior or audience. Action is already constrained where applicable. |
| [`KeyboardButtonRequestManagedBot`](../bot/src/main/scala/stelegram/bot/platform/bots/managed/KeyboardButtonRequestManagedBot.scala) | 2 → 2 | suggestedName, suggestedUsername | Independent selection filters and requested attributes. |
| [`LivePhoto`](../bot/src/main/scala/stelegram/bot/media/assets/photos/LivePhoto.scala) | 2 → 2 | mimeType, fileSize | Independent file, playback and presentation metadata. |
| [`MessageReactionUpdated`](../bot/src/main/scala/stelegram/bot/messaging/reactions/MessageReactionUpdated.scala) | 2 → 0 | user, actorChat | `Actor` |
| [`PollAnswer`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/answers/PollAnswer.scala) | 2 → 0 | voterChat, user | `Voter` |
| [`PreCheckoutQuery`](../bot/src/main/scala/stelegram/bot/commerce/payments/shipping/PreCheckoutQuery.scala) | 2 → 2 | shippingOptionId, orderInfo | Contact and shipping details can coexist. |
| [`ResponseParameters`](../bot/src/main/scala/stelegram/bot/platform/updates/ResponseParameters.scala) | 2 → 2 | migrateToChatId, retryAfter | Skipped, see above. |
| [`RichBlockAnimation`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/media/RichBlockAnimation.scala) | 2 → 2 | hasSpoiler, caption | Independent content, style and layout controls. |
| [`RichBlockPhoto`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/media/RichBlockPhoto.scala) | 2 → 2 | hasSpoiler, caption | Independent content, style and layout controls. |
| [`RichBlockVideo`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/media/RichBlockVideo.scala) | 2 → 2 | hasSpoiler, caption | Independent content, style and layout controls. |
| [`StoryAreaTypeSuggestedReaction`](../bot/src/main/scala/stelegram/bot/media/stories/areas/interactive/StoryAreaTypeSuggestedReaction.scala) | 2 → 2 | isDark, isFlipped | Independent display flags. |
| [`SuggestedPostApproved`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/SuggestedPostApproved.scala) | 2 → 2 | suggestedPostMessage, price | Price, date and source details can coexist. |
| [`SuggestedPostDeclined`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/SuggestedPostDeclined.scala) | 2 → 2 | suggestedPostMessage, comment | Price, date and source details can coexist. |
| [`SuggestedPostInfo`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/SuggestedPostInfo.scala) | 2 → 2 | price, sendDate | Price, date and source details can coexist. |
| [`SuggestedPostParameters`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/SuggestedPostParameters.scala) | 2 → 2 | price, sendDate | Price, date and source details can coexist. |
| [`TonNft`](../bot/src/main/scala/stelegram/bot/commerce/wallet/TonNft.scala) | 2 → 2 | collectionAddress, gift | Optional collection and gift references. |
| [`VideoNote`](../bot/src/main/scala/stelegram/bot/media/assets/recordings/video/VideoNote.scala) | 2 → 2 | thumbnail, fileSize | Independent file, playback and presentation metadata. |
| [`Voice`](../bot/src/main/scala/stelegram/bot/media/assets/recordings/audio/Voice.scala) | 2 → 2 | mimeType, fileSize | Independent file, playback and presentation metadata. |
| [`WidgetQueryWallet`](../bot/src/main/scala/stelegram/bot/platform/apps/widgets/WidgetQueryWallet.scala) | 2 → 0 | publicKey, stateInit | `Credentials` |

### Method requests

| Declaration | Before → after | Original optional fields | Decision |
| --- | ---: | --- | --- |
| [`SendPollRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendPollRequest.scala) | 27 → 18 | businessConnectionId, messageThreadId, questionParseMode, isAnonymous, type, allowsMultipleAnswers, allowsRevoting, shuffleOptions, allowAddingOptions, hideResultsUntilCloses, membersOnly, correctOptionIds, explanation, explanationParseMode, explanationMedia, openPeriod, closeDate, isClosed, description, descriptionParseMode, media, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, replyParameters, replyMarkup | `Kind`, `Deadline`, `TextFormat` |
| [`SendVideoRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendVideoRequest.scala) | 23 → 18 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, duration, width, height, thumbnail, cover, startTimestamp, caption, parseMode, showCaptionAboveMedia, hasSpoiler, supportsStreaming, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `InputCaption` |
| [`SendAnimationRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendAnimationRequest.scala) | 20 → 15 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, duration, width, height, thumbnail, caption, parseMode, showCaptionAboveMedia, hasSpoiler, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `InputCaption` |
| [`PromoteChatMemberRequest`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/PromoteChatMemberRequest.scala) | 18 → 12 | isAnonymous, canManageChat, canDeleteMessages, canManageVideoChats, canRestrictMembers, canPromoteMembers, canChangeInfo, canInviteUsers, canPostStories, canEditStories, canDeleteStories, canPostMessages, canEditMessages, canPinMessages, canManageTopics, canManageDirectMessages, canManageTags, canSendWelcomeMessages | `Scope` |
| [`SendAudioRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendAudioRequest.scala) | 18 → 15 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, caption, parseMode, duration, performer, title, thumbnail, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `TextFormat` |
| [`SendDocumentRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendDocumentRequest.scala) | 16 → 13 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, thumbnail, caption, parseMode, disableContentTypeDetection, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `TextFormat` |
| [`SendLivePhotoRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendLivePhotoRequest.scala) | 16 → 11 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, caption, parseMode, showCaptionAboveMedia, hasSpoiler, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `InputCaption` |
| [`SendLocationRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendLocationRequest.scala) | 16 → 11 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, horizontalAccuracy, livePeriod, heading, proximityAlertRadius, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `Tracking`, `DeliveryTopic` |
| [`SendPhotoRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendPhotoRequest.scala) | 16 → 11 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, caption, parseMode, showCaptionAboveMedia, hasSpoiler, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `InputCaption` |
| [`SendVenueRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendVenueRequest.scala) | 16 → 14 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, foursquareId, foursquareType, googlePlaceId, googlePlaceType, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic` |
| [`SendWidgetRequest`](../api/src/main/scala/stelegram/api/platform/integrations/widgets/domain/requests/SendWidgetRequest.scala) | 16 → 13 | messageThreadId, width, height, publicData, chatData, caption, parseMode, showCaptionAboveMedia, allowQueries, isShared, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, replyParameters, replyMarkup | `InputCaption` |
| [`SendVideoNoteRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendVideoNoteRequest.scala) | 15 → 13 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, duration, length, thumbnail, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic` |
| [`SendVoiceRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendVoiceRequest.scala) | 15 → 12 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, caption, parseMode, duration, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `TextFormat` |
| [`SetMySettingsRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/botprofile/domain/requests/SetMySettingsRequest.scala) | 15 → 15 | supportsInlineQueries, inlineQueryPlaceholder, needsInlineQueryLocation, inlineFeedbackShareDenominator, canJoinGroups, canReadAllGroupMessages, canConnectToBusiness, canManageBots, supportsGuestQueries, supportsJoinRequestQueries, hasTopicsEnabled, allowsUsersToCreateTopics, hasTopicSidebar, canCommunicateWithBots, callbackQueryMode | Each setting is a patch. An omitted setting can already be enabled. |
| [`SendContactRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendContactRequest.scala) | 14 → 12 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, lastName, vcard, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic` |
| [`SendMessageRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/text/domain/requests/SendMessageRequest.scala) | 14 → 11 | businessConnectionId, chatId, messageThreadId, directMessagesTopicId, ephemeralMessageParameters, parseMode, linkPreviewOptions, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `TextFormat` |
| [`CopyMessageRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/CopyMessageRequest.scala) | 13 → 10 | messageThreadId, directMessagesTopicId, videoStartTimestamp, caption, parseMode, showCaptionAboveMedia, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `TextFormat` |
| [`SendPaidMediaRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendPaidMediaRequest.scala) | 13 → 8 | businessConnectionId, messageThreadId, directMessagesTopicId, payload, caption, parseMode, showCaptionAboveMedia, disableNotification, protectContent, allowPaidBroadcast, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic`, `InputCaption` |
| [`SendDiceRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendDiceRequest.scala) | 11 → 9 | businessConnectionId, messageThreadId, directMessagesTopicId, emoji, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, suggestedPostParameters, replyParameters, replyMarkup | `DeliveryTopic` |
| [`SendSharedWidgetRequest`](../api/src/main/scala/stelegram/api/platform/integrations/widgets/domain/requests/SendSharedWidgetRequest.scala) | 11 → 8 | messageThreadId, chatData, caption, parseMode, showCaptionAboveMedia, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, replyParameters, replyMarkup | `InputCaption` |
| [`GetBusinessAccountGiftsRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/businessassets/domain/requests/GetBusinessAccountGiftsRequest.scala) | 10 → 10 | excludeUnsaved, excludeSaved, excludeUnlimited, excludeLimitedUpgradable, excludeLimitedNonUpgradable, excludeUnique, excludeFromBlockchain, sortByPrice, offset, limit | Composable filters and pagination. |
| [`GetChatGiftsRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/GetChatGiftsRequest.scala) | 10 → 10 | excludeUnsaved, excludeSaved, excludeUnlimited, excludeLimitedUpgradable, excludeLimitedNonUpgradable, excludeFromBlockchain, excludeUnique, sortByPrice, offset, limit | Composable filters and pagination. |
| [`GetUserGiftsRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/GetUserGiftsRequest.scala) | 8 → 8 | excludeUnlimited, excludeLimitedUpgradable, excludeLimitedNonUpgradable, excludeFromBlockchain, excludeUnique, sortByPrice, offset, limit | Composable filters and pagination. |
| [`SendMediaGroupRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendMediaGroupRequest.scala) | 8 → 6 | businessConnectionId, messageThreadId, directMessagesTopicId, disableNotification, protectContent, allowPaidBroadcast, messageEffectId, replyParameters | `DeliveryTopic` |
| [`ForwardMessageRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/ForwardMessageRequest.scala) | 7 → 5 | messageThreadId, directMessagesTopicId, videoStartTimestamp, disableNotification, protectContent, messageEffectId, suggestedPostParameters | `DeliveryTopic` |
| [`CopyMessagesRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/CopyMessagesRequest.scala) | 5 → 3 | messageThreadId, directMessagesTopicId, disableNotification, protectContent, removeCaption | `DeliveryTopic` |
| [`SendChecklistRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendChecklistRequest.scala) | 5 → 5 | disableNotification, protectContent, messageEffectId, replyParameters, replyMarkup | Independent delivery or context settings. |
| [`SendGiftRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/purchases/SendGiftRequest.scala) | 5 → 2 | userId, chatId, payForUpgrade, text, textParseMode | `Recipient`, `TextFormat` |
| [`SendMessageDraftRequest`](../api/src/main/scala/stelegram/api/messaging/interactions/chatactions/domain/requests/SendMessageDraftRequest.scala) | 5 → 2 | messageThreadId, text, parseMode, canStop, keepOnStop | `Stop`, `TextFormat` |
| [`AnswerCallbackQueryRequest`](../api/src/main/scala/stelegram/api/messaging/interactions/queries/domain/requests/AnswerCallbackQueryRequest.scala) | 4 → 4 | text, showAlert, url, cacheTime | Notification and URL options depend on the callback. Telegram allows separate fields. |
| [`CreateChatInviteLinkRequest`](../api/src/main/scala/stelegram/api/community/access/invites/domain/requests/CreateChatInviteLinkRequest.scala) | 4 → 2 | name, expireDate, memberLimit, createsJoinRequest | `Admission` |
| [`EditChatInviteLinkRequest`](../api/src/main/scala/stelegram/api/community/access/invites/domain/requests/EditChatInviteLinkRequest.scala) | 4 → 2 | name, expireDate, memberLimit, createsJoinRequest | `Admission` |
| [`ForwardMessagesRequest`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/ForwardMessagesRequest.scala) | 4 → 2 | messageThreadId, directMessagesTopicId, disableNotification, protectContent | `DeliveryTopic` |
| [`GetUpdatesRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/updates/domain/requests/GetUpdatesRequest.scala) | 4 → 4 | offset, limit, timeout, allowedUpdates | Independent pagination, polling or filter settings. Omission may preserve server state. |
| [`PostStoryRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/stories/domain/requests/PostStoryRequest.scala) | 4 → 3 | caption, parseMode, postToChatPage, protectContent | `TextFormat` |
| [`SavePreparedInlineMessageRequest`](../api/src/main/scala/stelegram/api/platform/integrations/webapps/domain/requests/SavePreparedInlineMessageRequest.scala) | 4 → 4 | allowUserChats, allowBotChats, allowGroupChats, allowChannelChats | Several chat categories can be enabled. |
| [`BanChatMemberRequest`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/bans/BanChatMemberRequest.scala) | 2 → 2 | untilDate, revokeMessages | Restriction settings and expiry vary separately. |
| [`CreateForumTopicRequest`](../api/src/main/scala/stelegram/api/community/management/forumtopics/domain/requests/CreateForumTopicRequest.scala) | 2 → 2 | iconColor, iconCustomEmojiId | Topic attributes and patches can coexist. |
| [`DeleteMyCommandsRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/commands/domain/requests/DeleteMyCommandsRequest.scala) | 2 → 2 | scope, languageCode | Scope and value can be supplied or cleared independently. |
| [`EditForumTopicRequest`](../api/src/main/scala/stelegram/api/community/management/forumtopics/domain/requests/EditForumTopicRequest.scala) | 2 → 2 | name, iconCustomEmojiId | Topic attributes and patches can coexist. |
| [`EditStoryRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/stories/domain/requests/EditStoryRequest.scala) | 2 → 1 | caption, parseMode | `TextFormat` |
| [`GetMyCommandsRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/commands/domain/requests/GetMyCommandsRequest.scala) | 2 → 2 | scope, languageCode | Scope and value can be supplied or cleared independently. |
| [`GetUserProfileAudiosRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/users/domain/requests/GetUserProfileAudiosRequest.scala) | 2 → 2 | offset, limit | Independent pagination, polling or filter settings. Omission may preserve server state. |
| [`GetUserProfilePhotosRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/users/domain/requests/GetUserProfilePhotosRequest.scala) | 2 → 2 | offset, limit | Independent pagination, polling or filter settings. Omission may preserve server state. |
| [`GiftPremiumSubscriptionRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/purchases/GiftPremiumSubscriptionRequest.scala) | 2 → 1 | text, textParseMode | `TextFormat` |
| [`PinChatMessageRequest`](../api/src/main/scala/stelegram/api/messaging/interactions/pinnedmessages/domain/requests/PinChatMessageRequest.scala) | 2 → 2 | businessConnectionId, disableNotification | Independent delivery or context settings. |
| [`RepostStoryRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/stories/domain/requests/RepostStoryRequest.scala) | 2 → 2 | postToChatPage, protectContent | Page visibility and content protection are independent. |
| [`RestrictChatMemberRequest`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/RestrictChatMemberRequest.scala) | 2 → 2 | useIndependentChatPermissions, untilDate | Restriction settings and expiry vary separately. |
| [`SendChatActionRequest`](../api/src/main/scala/stelegram/api/messaging/interactions/chatactions/domain/requests/SendChatActionRequest.scala) | 2 → 2 | businessConnectionId, messageThreadId | Independent delivery or context settings. |
| [`SetChatMenuButtonRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/commands/domain/requests/SetChatMenuButtonRequest.scala) | 2 → 2 | chatId, menuButton | Scope and value can be supplied or cleared independently. |
| [`SetMyCommandsRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/commands/domain/requests/SetMyCommandsRequest.scala) | 2 → 2 | scope, languageCode | Scope and value can be supplied or cleared independently. |
| [`SetMyDefaultAdministratorRightsRequest`](../api/src/main/scala/stelegram/api/community/access/defaultrights/domain/requests/SetMyDefaultAdministratorRightsRequest.scala) | 2 → 2 | rights, forChannels | Scope and clearing rights are separate operations. |
| [`SetMyDescriptionRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/botprofile/domain/requests/descriptions/SetMyDescriptionRequest.scala) | 2 → 2 | description, languageCode | Scope and value can be supplied or cleared independently. |
| [`SetMyNameRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/botprofile/domain/requests/SetMyNameRequest.scala) | 2 → 2 | name, languageCode | Scope and value can be supplied or cleared independently. |
| [`SetMyShortDescriptionRequest`](../api/src/main/scala/stelegram/api/platform/lifecycle/botprofile/domain/requests/descriptions/SetMyShortDescriptionRequest.scala) | 2 → 2 | shortDescription, languageCode | Scope and value can be supplied or cleared independently. |
| [`SetUserEmojiStatusRequest`](../api/src/main/scala/stelegram/api/accounts/profiles/users/domain/requests/SetUserEmojiStatusRequest.scala) | 2 → 0 | emojiStatusCustomEmojiId, emojiStatusExpirationDate | `EmojiStatus` |
| [`UnpinChatMessageRequest`](../api/src/main/scala/stelegram/api/messaging/interactions/pinnedmessages/domain/requests/UnpinChatMessageRequest.scala) | 2 → 0 | businessConnectionId, messageId | `Target` |
| [`UpgradeGiftRequest`](../api/src/main/scala/stelegram/api/accounts/commerce/businessassets/domain/requests/UpgradeGiftRequest.scala) | 2 → 2 | keepOriginalDetails, starCount | Original details and payment depend on the gift. |
| [`VerifyChatRequest`](../api/src/main/scala/stelegram/api/community/access/verification/domain/requests/VerifyChatRequest.scala) | 2 → 1 | customDescription, customDescriptionParseMode | `TextFormat` |
| [`VerifyUserRequest`](../api/src/main/scala/stelegram/api/community/access/verification/domain/requests/VerifyUserRequest.scala) | 2 → 1 | customDescription, customDescriptionParseMode | `TextFormat` |

### TL constructors

| Declaration | Before → after | Original optional fields | Decision |
| --- | ---: | --- | --- |
| [`ChatFull.ChannelFull`](../bot/src/main/scala/stelegram/tl/core/chats/groups/ChatFull.scala) | 36 → 30 | participantsCount, adminsCount, kickedCount, bannedCount, onlineCount, exportedInvite, migratedFromChatId, migratedFromMaxId, pinnedMsgId, stickerset, availableMinId, folderId, linkedChatId, location, slowmodeSeconds, slowmodeNextSendDate, statsDc, call, ttlPeriod, pendingSuggestions, groupcallDefaultJoinAs, themeEmoticon, requestsPending, recentRequesters, defaultSendAs, availableReactions, reactionsLimit, stories, wallpaper, boostsApplied, boostsUnrestrict, emojiset, botVerification, stargiftsCount, sendPaidMessagesStars, mainTab | `Removals`, `Migration`, `JoinRequests` |
| [`UserFull.UserFull`](../bot/src/main/scala/stelegram/tl/core/platform/identity/users/UserFull.scala) | 34 → 30 | about, personalPhoto, profilePhoto, fallbackPhoto, botInfo, pinnedMsgId, folderId, ttlPeriod, theme, privateForwardName, botGroupAdminRights, botBroadcastAdminRights, wallpaper, stories, businessWorkHours, businessLocation, businessGreetingMessage, businessAwayMessage, businessIntro, birthday, personalChannelId, personalChannelMessage, stargiftsCount, starrefProgram, botVerification, sendPaidMessagesStars, disallowedGifts, starsRating, starsMyPendingRating, starsMyPendingRatingDate, mainTab, savedMusic, note, botManagerId | `PersonalChannel`, `PendingRating` |
| [`Message.Message`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/Message.scala) | 29 → 27 | fromId, fromBoostsApplied, fromRank, savedPeerId, fwdFrom, viaBotId, viaBusinessBotId, guestchatViaFrom, replyTo, media, replyMarkup, entities, views, forwards, replies, editDate, postAuthor, groupedId, reactions, restrictionReason, ttlPeriod, quickReplyShortcutId, effect, factcheck, reportDeliveryUntilDate, paidMessageStars, suggestedPost, scheduleRepeatPeriod, summaryFromLanguage | `Statistics` |
| [`StarsTransaction.StarsTransaction`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/stars/StarsTransaction.scala) | 19 → 13 | title, description, photo, transactionDate, transactionUrl, botPayload, msgId, extendedMedia, subscriptionPeriod, giveawayPostId, stargift, floodskipNumber, starrefCommissionPermille, starrefPeer, starrefAmount, paidMessages, premiumGiftMonths, adsProceedsFromDate, adsProceedsToDate | `Payment`, `Referral`, `AdPeriod` (partial) |
| [`User.User`](../bot/src/main/scala/stelegram/tl/core/platform/identity/users/User.scala) | 19 → 17 | accessHash, firstName, lastName, username, phone, photo, status, botInfoVersion, restrictionReason, botInlinePlaceholder, langCode, emojiStatus, usernames, storiesMaxId, color, profileColor, botActiveUsers, botVerificationIcon, sendPaidMessagesStars | `BotInfo`, `Restrictions` |
| [`Chat.Channel`](../bot/src/main/scala/stelegram/tl/core/chats/groups/Chat.scala) | 17 → 16 | accessHash, username, restrictionReason, adminRights, bannedRights, defaultBannedRights, participantsCount, usernames, storiesMaxId, color, profileColor, emojiStatus, level, subscriptionUntilDate, botVerificationIcon, sendPaidMessagesStars, linkedMonoforumId | `Restrictions` |
| [`StarGift.StarGift`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/StarGift.scala) | 17 → 6 | availabilityRemains, availabilityTotal, availabilityResale, firstSaleDate, lastSaleDate, upgradeStars, resellMinStars, title, releasedBy, perUserTotal, perUserRemains, lockedUntilDate, auctionSlug, giftsPerRound, auctionStartDate, upgradeVariants, background | `Supply`, `SalePeriod`, `UserLimit`, `AuctionInfo`, `Resale` |
| [`SavedStarGift.SavedStarGift`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/owned/SavedStarGift.scala) | 15 → 15 | fromId, message, msgId, savedId, convertStars, upgradeStars, canExportAt, transferStars, canTransferAt, canResellAt, collectionId, prepaidUpgradeHash, dropOriginalDetailsStars, giftNum, canCraftAt | Skipped, see above. |
| [`StarGift.StarGiftUnique`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/StarGift.scala) | 14 → 11 | ownerId, ownerName, ownerAddress, giftAddress, resellAmount, releasedBy, valueAmount, valueCurrency, valueUsdAmount, themePeer, peerColor, hostId, offerMinStars, craftChancePermille | `Valuation` |
| [`WebPage.WebPage`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/web/WebPage.scala) | 14 → 10 | type, siteName, title, description, photo, embedUrl, embedType, embedWidth, embedHeight, duration, author, document, cachedPage, attributes | `Embed`, `EmbedSize` |
| [`ChatFull.ChatFull`](../bot/src/main/scala/stelegram/tl/core/chats/groups/ChatFull.scala) | 13 → 11 | chatPhoto, exportedInvite, botInfo, pinnedMsgId, folderId, call, ttlPeriod, groupcallDefaultJoinAs, themeEmoticon, requestsPending, recentRequesters, availableReactions, reactionsLimit | `JoinRequests` |
| [`Config.Config`](../bot/src/main/scala/stelegram/tl/core/platform/common/network/Config.scala) | 11 → 8 | tmpSessions, autoupdateUrlPrefix, gifSearchUsername, venueSearchUsername, imgSearchUsername, staticMapsProvider, suggestedLangCode, langPackVersion, baseLangPackVersion, reactionsDefault, autologinToken | `LanguagePack` |
| [`MessageAction.MessageActionStarGift`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 11 → 8 | message, convertStars, upgradeMsgId, upgradeStars, fromId, peer, savedId, prepaidUpgradeHash, giftMsgId, toId, giftNum | `Upgrade`, `SavedGift` (partial) |
| [`PeerNotifySettings.PeerNotifySettings`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/notifications/PeerNotifySettings.scala) | 11 → 11 | showPreviews, silent, muteUntil, iosSound, androidSound, otherSound, storiesMuted, storiesHideSender, storiesIosSound, storiesAndroidSound, storiesOtherSound | Separate presence bits. |
| [`MessageAction.MessageActionStarGiftUnique`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 10 → 8 | canExportAt, transferStars, fromId, peer, savedId, resaleAmount, canTransferAt, canResellAt, dropOriginalDetailsStars, canCraftAt | `SavedGift` (partial) |
| [`MessageFwdHeader.MessageFwdHeader`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/origins/MessageFwdHeader.scala) | 10 → 8 | fromId, fromName, channelPost, postAuthor, savedFromPeer, savedFromMsgId, savedFromId, savedFromName, savedDate, psaType | `SavedSource` |
| [`MessageReplyHeader.MessageReplyHeader`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/replies/MessageReplyHeader.scala) | 10 → 5 | replyToMsgId, replyToPeerId, replyFrom, replyMedia, replyToTopId, quoteText, quoteEntities, quoteOffset, todoItemId, pollOption | `Part`, `Quotation` |
| [`PeerSettings.PeerSettings`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/PeerSettings.scala) | 10 → 6 | geoDistance, requestChatTitle, requestChatDate, businessBotId, businessBotManageUrl, chargePaidMessageStars, registrationMonth, phoneCountry, nameChangeDate, photoChangeDate | `ChatRequest`, `BusinessBot` |
| [`StoryItem.StoryItem`](../bot/src/main/scala/stelegram/tl/core/media/stories/StoryItem.scala) | 10 → 10 | fromId, fwdFrom, caption, entities, mediaAreas, privacy, views, sentReaction, albums, music | Separate presence bits. |
| [`BotInfo.BotInfo`](../bot/src/main/scala/stelegram/tl/core/platform/bots/BotInfo.scala) | 9 → 9 | userId, description, descriptionPhoto, descriptionDocument, commands, menuButton, privacyPolicyUrl, appSettings, verifierSettings | Separate presence bits. |
| [`ExportedChatInvite.ChatInviteExported`](../bot/src/main/scala/stelegram/tl/core/chats/members/invitations/ExportedChatInvite.scala) | 8 → 8 | startDate, expireDate, usageLimit, usage, requested, subscriptionExpired, title, subscriptionPricing | Separate presence bits. |
| [`GroupCall.GroupCall`](../bot/src/main/scala/stelegram/tl/core/chats/groups/calls/GroupCall.scala) | 8 → 8 | title, streamDcId, recordStartDate, scheduleDate, unmutedVideoCount, inviteLink, sendPaidMessagesStars, defaultSendAs | Separate presence bits. |
| [`InputReplyTo.InputReplyToMessage`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/replies/InputReplyTo.scala) | 8 → 3 | topMsgId, replyToPeerId, quoteText, quoteEntities, quoteOffset, monoforumPeerId, todoItemId, pollOption | `Part`, `Quotation` |
| [`SponsoredMessage.SponsoredMessage`](../bot/src/main/scala/stelegram/tl/core/commerce/promotions/SponsoredMessage.scala) | 8 → 6 | entities, photo, media, color, sponsorInfo, additionalInfo, minDisplayDuration, maxDisplayDuration | `DisplayDuration` |
| [`GroupCallParticipant.GroupCallParticipant`](../bot/src/main/scala/stelegram/tl/core/chats/groups/calls/participants/GroupCallParticipant.scala) | 7 → 7 | activeDate, volume, about, raiseHandRating, video, presentation, paidStarsTotal | Separate presence bits. |
| [`InputPeerNotifySettings.InputPeerNotifySettings`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/notifications/InputPeerNotifySettings.scala) | 7 → 7 | showPreviews, silent, muteUntil, sound, storiesMuted, storiesHideSender, storiesSound | Separate presence bits. |
| [`InputSecureValue.InputSecureValue`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/InputSecureValue.scala) | 7 → 0 | data, frontSide, reverseSide, selfie, translation, files, plainData | `Element` |
| [`Password.Password`](../bot/src/main/scala/stelegram/tl/namespaces/access/account/passwords/Password.scala) | 7 → 4 | currentAlgo, srpB, srpId, hint, emailUnconfirmedPattern, pendingResetDate, loginEmailPattern | `PasswordState` |
| [`SecureValue.SecureValue`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/SecureValue.scala) | 7 → 0 | data, frontSide, reverseSide, selfie, translation, files, plainData | `Element` |
| [`UniqueStarGiftValueInfo.UniqueStarGiftValueInfo`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/gifts/collections/UniqueStarGiftValueInfo.scala) | 7 → 3 | lastSaleDate, lastSalePrice, floorPrice, averagePrice, listedCount, fragmentListedCount, fragmentListedUrl | `LastSale`, `Listing` |
| [`UrlAuthResult.UrlAuthResultRequest`](../bot/src/main/scala/stelegram/tl/core/platform/identity/security/authorization/UrlAuthResult.scala) | 7 → 3 | browser, platform, ip, region, matchCodes, userIdHint, verifiedAppName | `Requester` |
| [`WallPaperSettings.WallPaperSettings`](../bot/src/main/scala/stelegram/tl/core/media/assets/photos/wallpapers/WallPaperSettings.scala) | 7 → 5 | backgroundColor, secondBackgroundColor, thirdBackgroundColor, fourthBackgroundColor, intensity, rotation, emoticon | `Gradient` |
| [`MessageAction.MessageActionGiftCode`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 6 → 2 | boostPeer, currency, amount, cryptoCurrency, cryptoAmount, message | `Payment`, `CryptoPayment` |
| [`PaymentForm.PaymentForm`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/checkout/PaymentForm.scala) | 6 → 4 | photo, nativeProvider, nativeParams, additionalMethods, savedInfo, savedCredentials | `NativeProvider` |
| [`PollResults.PollResults`](../bot/src/main/scala/stelegram/tl/core/messaging/content/polls/answers/PollResults.scala) | 6 → 4 | results, totalVoters, recentVoters, solution, solutionEntities, solutionMedia | `Explanation` (partial) |
| [`AiComposeTone.AiComposeTone`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/composition/ai/AiComposeTone.scala) | 5 → 5 | emojiId, prompt, installsCount, authorId, exampleEnglish | Separate presence bits. |
| [`Boost.Boost`](../bot/src/main/scala/stelegram/tl/core/chats/boosts/Boost.scala) | 5 → 4 | userId, giveawayMsgId, usedGiftSlug, multiplier, stars | `GiveawaySource` |
| [`BoostsStatus.BoostsStatus`](../bot/src/main/scala/stelegram/tl/namespaces/services/premium/BoostsStatus.scala) | 5 → 4 | giftBoosts, nextLevelBoosts, premiumAudience, prepaidGiveaways, myBoostSlots | `CurrentBoost` |
| [`BotAppSettings.BotAppSettings`](../bot/src/main/scala/stelegram/tl/core/platform/bots/applications/BotAppSettings.scala) | 5 → 5 | placeholderPath, backgroundColor, backgroundDarkColor, headerColor, headerDarkColor | Separate presence bits. |
| [`BotInlineResult.BotInlineResult`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineResult.scala) | 5 → 5 | title, description, url, thumb, content | Separate presence bits. |
| [`ChatInvite.ChatInvite`](../bot/src/main/scala/stelegram/tl/core/chats/members/invitations/ChatInvite.scala) | 5 → 5 | about, participants, subscriptionPricing, subscriptionFormId, botVerification | Separate presence bits. |
| [`DraftMessage.DraftMessage`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/composition/DraftMessage.scala) | 5 → 5 | replyTo, entities, media, effect, suggestedPost | Separate presence bits. |
| [`InputBotInlineResult.InputBotInlineResult`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineResult.scala) | 5 → 5 | title, description, url, thumb, content | Separate presence bits. |
| [`InputMedia.InputMediaPoll`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 5 → 3 | correctAnswers, attachedMedia, solution, solutionEntities, solutionMedia | `Explanation` (partial) |
| [`InputMedia.InputMediaUploadedDocument`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 5 → 5 | thumb, stickers, videoCover, videoTimestamp, ttlSeconds | Separate presence bits. |
| [`LangPackString.LangPackStringPluralized`](../bot/src/main/scala/stelegram/tl/core/platform/common/network/language/LangPackString.scala) | 5 → 5 | zeroValue, oneValue, twoValue, fewValue, manyValue | Separate presence bits. |
| [`Message.MessageService`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/Message.scala) | 5 → 5 | fromId, savedPeerId, replyTo, reactions, ttlPeriod | Separate presence bits. |
| [`MessageMedia.MessageMediaDocument`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 5 → 5 | document, altDocuments, videoCover, videoTimestamp, ttlSeconds | Skipped, see above. |
| [`PageBlock.PageBlockEmbed`](../bot/src/main/scala/stelegram/tl/core/messaging/content/rich/pages/PageBlock.scala) | 5 → 3 | url, html, posterPhotoId, w, h | `Size` |
| [`PageRelatedArticle.PageRelatedArticle`](../bot/src/main/scala/stelegram/tl/core/messaging/content/rich/pages/PageRelatedArticle.scala) | 5 → 5 | title, description, photoId, author, publishedDate | Separate presence bits. |
| [`PasswordInputSettings.PasswordInputSettings`](../bot/src/main/scala/stelegram/tl/namespaces/access/account/passwords/PasswordInputSettings.scala) | 5 → 2 | newAlgo, newPasswordHash, hint, email, newSecureSettings | `NewPassword` |
| [`SentCodeType.SentCodeTypeFirebaseSms`](../bot/src/main/scala/stelegram/tl/namespaces/access/auth/codes/SentCodeType.scala) | 5 → 1 | nonce, playIntegrityProjectId, playIntegrityNonce, receipt, pushTimeout | `PlayIntegrity`, `PushNotification` |
| [`StarsStatus.StarsStatus`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/StarsStatus.scala) | 5 → 5 | subscriptions, subscriptionsNextOffset, subscriptionsMissingBalance, history, nextOffset | Separate presence bits. |
| [`StickerSet.StickerSet`](../bot/src/main/scala/stelegram/tl/core/media/assets/stickers/StickerSet.scala) | 5 → 2 | installedDate, thumbs, thumbDcId, thumbVersion, thumbDocumentId | `Thumbnails` |
| [`Updates.UpdateShortChatMessage`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Updates.scala) | 5 → 5 | fwdFrom, viaBotId, replyTo, entities, ttlPeriod | Separate presence bits. |
| [`Updates.UpdateShortMessage`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Updates.scala) | 5 → 5 | fwdFrom, viaBotId, replyTo, entities, ttlPeriod | Separate presence bits. |
| [`BotInlineMessage.BotInlineMessageMediaGeo`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | 4 → 1 | heading, period, proximityNotificationRadius, replyMarkup | `Tracking` |
| [`BotInlineResult.BotInlineMediaResult`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineResult.scala) | 4 → 2 | photo, document, title, description | `Media` |
| [`CheckedGiftCode.CheckedGiftCode`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/gifts/CheckedGiftCode.scala) | 4 → 4 | fromId, giveawayMsgId, toId, usedDate | Separate presence bits. |
| [`Dialog.Dialog`](../bot/src/main/scala/stelegram/tl/core/chats/groups/dialogs/Dialog.scala) | 4 → 4 | pts, draft, folderId, ttlPeriod | Separate presence bits. |
| [`InputBotInlineMessage.InputBotInlineMessageMediaGeo`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | 4 → 1 | heading, period, proximityNotificationRadius, replyMarkup | `Tracking` |
| [`InputChatPhoto.InputChatUploadedPhoto`](../bot/src/main/scala/stelegram/tl/core/media/assets/photos/profiles/InputChatPhoto.scala) | 4 → 4 | file, video, videoStartTs, videoEmojiMarkup | Separate presence bits. |
| [`InputMedia.InputMediaDocument`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 4 → 4 | videoCover, videoTimestamp, ttlSeconds, query | Separate presence bits. |
| [`InputMedia.InputMediaInvoice`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 4 → 4 | photo, provider, startParam, extendedMedia | Separate presence bits. |
| [`InputThemeSettings.InputThemeSettings`](../bot/src/main/scala/stelegram/tl/core/chats/appearance/themes/InputThemeSettings.scala) | 4 → 2 | outboxAccentColor, messageColors, wallpaper, wallpaperSettings | `WallpaperInfo` |
| [`Invoice.Invoice`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/Invoice.scala) | 4 → 2 | maxTipAmount, suggestedTipAmounts, termsUrl, subscriptionPeriod | `Tips` |
| [`MessageAction.MessageActionTopicEdit`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 4 → 4 | title, iconEmojiId, closed, hidden | Separate presence bits. |
| [`MessageExtendedMedia.MessageExtendedMediaPreview`](../bot/src/main/scala/stelegram/tl/core/media/assets/paid/MessageExtendedMedia.scala) | 4 → 2 | w, h, thumb, videoDuration | `Size` |
| [`MessageMedia.MessageMediaGiveaway`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 4 → 2 | countriesIso2, prizeDescription, months, stars | `Prize` |
| [`MessageMedia.MessageMediaGiveawayResults`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 4 → 2 | additionalPeersCount, months, stars, prizeDescription | `Prize` |
| [`MessageReplies.MessageReplies`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageReplies.scala) | 4 → 3 | recentRepliers, channelId, maxId, readMaxId | `CommentThread` |
| [`PaymentReceipt.PaymentReceipt`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/checkout/PaymentReceipt.scala) | 4 → 4 | photo, info, shipping, tipAmount | Separate presence bits. |
| [`PaymentRequestedInfo.PaymentRequestedInfo`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/credentials/PaymentRequestedInfo.scala) | 4 → 4 | name, phone, email, shippingAddress | Separate presence bits. |
| [`PeerColorOption.PeerColorOption`](../bot/src/main/scala/stelegram/tl/namespaces/system/help/appearance/PeerColorOption.scala) | 4 → 4 | colors, darkColors, channelMinLevel, groupMinLevel | Separate presence bits. |
| [`PromoData.PromoData`](../bot/src/main/scala/stelegram/tl/namespaces/system/help/PromoData.scala) | 4 → 4 | peer, psaType, psaMessage, customPendingSuggestion | Skipped, see above. |
| [`RequestedPeer.RequestedPeerUser`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestedPeer.scala) | 4 → 2 | firstName, lastName, username, photo | `Name` |
| [`RequestPeerType.RequestPeerTypeChat`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestPeerType.scala) | 4 → 4 | hasUsername, forum, userAdminRights, botAdminRights | Separate presence bits. |
| [`ResaleStarGifts.ResaleStarGifts`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/gifts/collections/ResaleStarGifts.scala) | 4 → 2 | nextOffset, attributes, attributesHash, counters | `AttributesInfo` |
| [`StarGiftAuctionUserState.StarGiftAuctionUserState`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/auctions/states/StarGiftAuctionUserState.scala) | 4 → 0 | bidAmount, bidDate, minBidAmount, bidPeer | `Bid` |
| [`StarsSubscription.StarsSubscription`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/stars/subscriptions/StarsSubscription.scala) | 4 → 4 | chatInviteHash, title, photo, invoiceSlug | Separate presence bits. |
| [`StoryViews.StoryViews`](../bot/src/main/scala/stelegram/tl/core/media/stories/views/StoryViews.scala) | 4 → 4 | forwardsCount, reactions, reactionsCount, recentViewers | Separate presence bits. |
| [`Theme.Theme`](../bot/src/main/scala/stelegram/tl/core/chats/appearance/Theme.scala) | 4 → 4 | document, settings, emoticon, installsCount | Separate presence bits. |
| [`Update.UpdateMessagePoll`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 4 → 2 | peer, msgId, topMsgId, poll | `Source` |
| [`AppUpdate.AppUpdate`](../bot/src/main/scala/stelegram/tl/namespaces/system/help/app/AppUpdate.scala) | 3 → 3 | document, url, sticker | Separate presence bits. |
| [`Authorization.Authorization`](../bot/src/main/scala/stelegram/tl/namespaces/access/auth/Authorization.scala) | 3 → 2 | otherwiseReloginDays, tmpSessions, futureAuthToken | `PasswordSetup` |
| [`BotResults.BotResults`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/interactions/inline/BotResults.scala) | 3 → 3 | nextOffset, switchPm, switchWebview | Separate presence bits. |
| [`Chat.Chat`](../bot/src/main/scala/stelegram/tl/core/chats/groups/Chat.scala) | 3 → 3 | migratedTo, adminRights, defaultBannedRights | Separate presence bits. |
| [`CodeSettings.CodeSettings`](../bot/src/main/scala/stelegram/tl/core/platform/common/settings/CodeSettings.scala) | 3 → 1 | logoutTokens, token, appSandbox | `Device` |
| [`DiscussionMessage.DiscussionMessage`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/history/DiscussionMessage.scala) | 3 → 3 | maxId, readInboxMaxId, readOutboxMaxId | Separate presence bits. |
| [`DocumentAttribute.DocumentAttributeAudio`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/documents/DocumentAttribute.scala) | 3 → 3 | title, performer, waveform | Separate presence bits. |
| [`DocumentAttribute.DocumentAttributeVideo`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/documents/DocumentAttribute.scala) | 3 → 3 | preloadPrefixSize, videoStartTs, videoCodec | Separate presence bits. |
| [`GeoPointAddress.GeoPointAddress`](../bot/src/main/scala/stelegram/tl/core/media/places/GeoPointAddress.scala) | 3 → 3 | state, city, street | Separate presence bits. |
| [`GiveawayInfo.GiveawayInfo`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/GiveawayInfo.scala) | 3 → 3 | joinedTooEarlyDate, adminDisallowedChatId, disallowedCountry | Separate presence bits. |
| [`GiveawayInfo.GiveawayInfoResults`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/GiveawayInfo.scala) | 3 → 3 | giftCodeSlug, starsPrize, activatedCount | Separate presence bits. |
| [`InputMedia.InputMediaDocumentExternal`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 3 → 3 | ttlSeconds, videoCover, videoTimestamp | Separate presence bits. |
| [`InputMedia.InputMediaGeoLive`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 3 → 3 | heading, period, proximityNotificationRadius | Skipped, see above. |
| [`InputMedia.InputMediaUploadedPhoto`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 3 → 2 | stickers, ttlSeconds, video | `LivePhoto` |
| [`InputStorePaymentPurpose.InputStorePaymentPremiumGiveaway`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/credentials/InputStorePaymentPurpose.scala) | 3 → 3 | additionalPeers, countriesIso2, prizeDescription | Separate presence bits. |
| [`InputStorePaymentPurpose.InputStorePaymentStarsGiveaway`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/credentials/InputStorePaymentPurpose.scala) | 3 → 3 | additionalPeers, countriesIso2, prizeDescription | Separate presence bits. |
| [`InputWebFileLocation.InputWebFileAudioAlbumThumbLocation`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/web/InputWebFileLocation.scala) | 3 → 1 | document, title, performer | `Album` |
| [`MessageAction.MessageActionGiftPremium`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 3 → 1 | cryptoCurrency, cryptoAmount, message | `CryptoPayment` |
| [`MessageAction.MessageActionGiftStars`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 3 → 1 | cryptoCurrency, cryptoAmount, transactionId | `CryptoPayment` |
| [`MessageAction.MessageActionPaymentSentMe`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 3 → 3 | info, shippingOptionId, subscriptionUntilDate | Skipped, see above. |
| [`MessageAction.MessageActionSuggestedPostApproval`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 3 → 2 | rejectComment, scheduleDate, price | `Decision` |
| [`MessageMedia.MessageMediaInvoice`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 3 → 3 | photo, receiptMsgId, extendedMedia | Separate presence bits. |
| [`MessageMedia.MessageMediaPhoto`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 3 → 2 | photo, ttlSeconds, video | `LivePhoto` |
| [`Messages.MessagesSlice`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/Messages.scala) | 3 → 3 | nextRate, offsetIdOffset, searchFlood | Separate presence bits. |
| [`MessageViews.MessageViews`](../bot/src/main/scala/stelegram/tl/core/messaging/events/stats/messages/MessageViews.scala) | 3 → 3 | views, forwards, replies | Separate presence bits. |
| [`PageTableCell.PageTableCell`](../bot/src/main/scala/stelegram/tl/core/messaging/content/rich/pages/layout/PageTableCell.scala) | 3 → 3 | text, colspan, rowspan | Separate presence bits. |
| [`Poll.Poll`](../bot/src/main/scala/stelegram/tl/core/messaging/content/polls/Poll.scala) | 3 → 1 | closePeriod, closeDate, countriesIso2 | `Deadline` |
| [`PollAnswer.PollAnswer`](../bot/src/main/scala/stelegram/tl/core/messaging/content/polls/answers/PollAnswer.scala) | 3 → 1 | media, addedBy, date | `Author` |
| [`ReactionsNotifySettings.ReactionsNotifySettings`](../bot/src/main/scala/stelegram/tl/core/messaging/reactions/settings/ReactionsNotifySettings.scala) | 3 → 3 | messagesNotifyFrom, storiesNotifyFrom, pollVotesNotifyFrom | Separate presence bits. |
| [`RequestedPeer.RequestedPeerChannel`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestedPeer.scala) | 3 → 3 | title, username, photo | Separate presence bits. |
| [`RequestPeerType.RequestPeerTypeBroadcast`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestPeerType.scala) | 3 → 3 | hasUsername, userAdminRights, botAdminRights | Separate presence bits. |
| [`SponsoredMessages.SponsoredMessages`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/interactions/SponsoredMessages.scala) | 3 → 3 | postsBetween, startDelay, betweenDelay | Separate presence bits. |
| [`StarGiftAuctionState.StarGiftAuctionStateFinished`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/auctions/states/StarGiftAuctionState.scala) | 3 → 1 | listedCount, fragmentListedCount, fragmentListedUrl | `Listing` |
| [`StarRefProgram.StarRefProgram`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/stars/referrals/StarRefProgram.scala) | 3 → 3 | durationMonths, endDate, dailyRevenuePerUser | Separate presence bits. |
| [`StoryFwdHeader.StoryFwdHeader`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/origins/StoryFwdHeader.scala) | 3 → 3 | from, fromName, storyId | Separate presence bits. |
| [`ThemeSettings.ThemeSettings`](../bot/src/main/scala/stelegram/tl/core/chats/appearance/ThemeSettings.scala) | 3 → 3 | outboxAccentColor, messageColors, wallpaper | Separate presence bits. |
| [`Update.UpdateChannelParticipant`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 3 → 3 | prevParticipant, newParticipant, invite | Separate presence bits. |
| [`Update.UpdateChatParticipant`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 3 → 3 | prevParticipant, newParticipant, invite | Separate presence bits. |
| [`Update.UpdateNewAuthorization`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 3 → 0 | date, device, location | `Confirmation` |
| [`Updates.UpdateShortSentMessage`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Updates.scala) | 3 → 3 | media, entities, ttlPeriod | Separate presence bits. |
| [`AvailableEffect.AvailableEffect`](../bot/src/main/scala/stelegram/tl/core/media/entertainment/effects/AvailableEffect.scala) | 2 → 2 | staticIconId, effectAnimationId | Separate presence bits. |
| [`AvailableReaction.AvailableReaction`](../bot/src/main/scala/stelegram/tl/core/messaging/reactions/AvailableReaction.scala) | 2 → 0 | aroundAnimation, centerIcon | `Effects` |
| [`BotCallbackAnswer.BotCallbackAnswer`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/interactions/inline/BotCallbackAnswer.scala) | 2 → 2 | message, url | Skipped, see above. |
| [`BotInlineMessage.BotInlineMessageMediaAuto`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`BotInlineMessage.BotInlineMessageMediaInvoice`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | 2 → 2 | photo, replyMarkup | Separate presence bits. |
| [`BotInlineMessage.BotInlineMessageMediaWebPage`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`BotInlineMessage.BotInlineMessageText`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`BusinessBotRecipients.BusinessBotRecipients`](../bot/src/main/scala/stelegram/tl/core/commerce/business/recipients/BusinessBotRecipients.scala) | 2 → 2 | users, excludeUsers | Separate presence bits. |
| [`BusinessChatLink.BusinessChatLink`](../bot/src/main/scala/stelegram/tl/core/commerce/business/links/BusinessChatLink.scala) | 2 → 2 | entities, title | Separate presence bits. |
| [`ChannelAdminLogEventAction.ChannelAdminLogEventActionPinTopic`](../bot/src/main/scala/stelegram/tl/core/chats/members/permissions/log/ChannelAdminLogEventAction.scala) | 2 → 2 | prevTopic, newTopic | Separate presence bits. |
| [`ChannelParticipant.ChannelParticipant`](../bot/src/main/scala/stelegram/tl/core/chats/members/ChannelParticipant.scala) | 2 → 2 | subscriptionUntilDate, rank | Separate presence bits. |
| [`ChannelParticipant.ChannelParticipantAdmin`](../bot/src/main/scala/stelegram/tl/core/chats/members/ChannelParticipant.scala) | 2 → 1 | inviterId, rank | `SelfInvite` |
| [`ChannelParticipant.ChannelParticipantSelf`](../bot/src/main/scala/stelegram/tl/core/chats/members/ChannelParticipant.scala) | 2 → 2 | subscriptionUntilDate, rank | Separate presence bits. |
| [`ChannelParticipantsFilter.ChannelParticipantsMentions`](../bot/src/main/scala/stelegram/tl/core/chats/members/ChannelParticipantsFilter.scala) | 2 → 2 | q, topMsgId | Separate presence bits. |
| [`ChatInviteImporter.ChatInviteImporter`](../bot/src/main/scala/stelegram/tl/core/chats/members/invitations/ChatInviteImporter.scala) | 2 → 2 | about, approvedBy | Separate presence bits. |
| [`CountryCode.CountryCode`](../bot/src/main/scala/stelegram/tl/namespaces/system/help/locales/CountryCode.scala) | 2 → 2 | prefixes, patterns | Separate presence bits. |
| [`DialogFilter.DialogFilter`](../bot/src/main/scala/stelegram/tl/core/chats/groups/dialogs/filters/DialogFilter.scala) | 2 → 2 | emoticon, color | Separate presence bits. |
| [`DialogFilter.DialogFilterChatlist`](../bot/src/main/scala/stelegram/tl/core/chats/groups/dialogs/filters/DialogFilter.scala) | 2 → 2 | emoticon, color | Separate presence bits. |
| [`Document.Document`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/documents/Document.scala) | 2 → 2 | thumbs, videoThumbs | Separate presence bits. |
| [`FactCheck.FactCheck`](../bot/src/main/scala/stelegram/tl/core/messaging/events/read/FactCheck.scala) | 2 → 0 | country, text | `Details` |
| [`ForumTopic.ForumTopic`](../bot/src/main/scala/stelegram/tl/core/chats/forums/ForumTopic.scala) | 2 → 2 | iconEmojiId, draft | Separate presence bits. |
| [`GlobalPrivacySettings.GlobalPrivacySettings`](../bot/src/main/scala/stelegram/tl/core/platform/identity/security/privacy/GlobalPrivacySettings.scala) | 2 → 2 | noncontactPeersPaidStars, disallowedGifts | Separate presence bits. |
| [`InputBotInlineMessage.InputBotInlineMessageMediaAuto`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`InputBotInlineMessage.InputBotInlineMessageMediaInvoice`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | 2 → 2 | photo, replyMarkup | Separate presence bits. |
| [`InputBotInlineMessage.InputBotInlineMessageMediaWebPage`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`InputBotInlineMessage.InputBotInlineMessageText`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | 2 → 2 | entities, replyMarkup | Separate presence bits. |
| [`InputBotInlineResult.InputBotInlineResultDocument`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineResult.scala) | 2 → 2 | title, description | Separate presence bits. |
| [`InputBusinessBotRecipients.InputBusinessBotRecipients`](../bot/src/main/scala/stelegram/tl/core/commerce/business/recipients/InputBusinessBotRecipients.scala) | 2 → 2 | users, excludeUsers | Separate presence bits. |
| [`InputBusinessChatLink.InputBusinessChatLink`](../bot/src/main/scala/stelegram/tl/core/commerce/business/links/InputBusinessChatLink.scala) | 2 → 2 | entities, title | Separate presence bits. |
| [`InputFileLocation.InputGroupCallStream`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/InputFileLocation.scala) | 2 → 0 | videoChannel, videoQuality | `Video` |
| [`InputInvoice.InputInvoiceStarGiftAuctionBid`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/InputInvoice.scala) | 2 → 2 | peer, message | Separate presence bits. |
| [`InputMedia.InputMediaPhoto`](../bot/src/main/scala/stelegram/tl/core/media/inputs/InputMedia.scala) | 2 → 1 | ttlSeconds, video | `LivePhoto` |
| [`InputStickerSetItem.InputStickerSetItem`](../bot/src/main/scala/stelegram/tl/core/media/assets/stickers/inputs/InputStickerSetItem.scala) | 2 → 2 | maskCoords, keywords | Separate presence bits. |
| [`InputStorePaymentPurpose.InputStorePaymentPremiumGiftCode`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/credentials/InputStorePaymentPurpose.scala) | 2 → 2 | boostPeer, message | Separate presence bits. |
| [`KeyboardButton.InputKeyboardButtonUrlAuth`](../bot/src/main/scala/stelegram/tl/core/messaging/content/keyboards/KeyboardButton.scala) | 2 → 2 | style, fwdText | Separate presence bits. |
| [`KeyboardButton.KeyboardButtonRequestPoll`](../bot/src/main/scala/stelegram/tl/core/messaging/content/keyboards/KeyboardButton.scala) | 2 → 2 | style, quiz | Separate presence bits. |
| [`KeyboardButton.KeyboardButtonSwitchInline`](../bot/src/main/scala/stelegram/tl/core/messaging/content/keyboards/KeyboardButton.scala) | 2 → 2 | style, peerTypes | Separate presence bits. |
| [`KeyboardButton.KeyboardButtonUrlAuth`](../bot/src/main/scala/stelegram/tl/core/messaging/content/keyboards/KeyboardButton.scala) | 2 → 2 | style, fwdText | Separate presence bits. |
| [`MessageAction.MessageActionBotAllowed`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 2 → 0 | domain, app | `Reason` |
| [`MessageAction.MessageActionConferenceCall`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 2 → 1 | duration, otherParticipants | `Participation` |
| [`MessageAction.MessageActionPaymentSent`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 2 → 2 | invoiceSlug, subscriptionUntilDate | Skipped, see above. |
| [`MessageAction.MessageActionPhoneCall`](../bot/src/main/scala/stelegram/tl/core/messaging/events/MessageAction.scala) | 2 → 2 | reason, duration | Separate presence bits. |
| [`MessageMedia.MessageMediaGeoLive`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/MessageMedia.scala) | 2 → 2 | heading, proximityNotificationRadius | Separate presence bits. |
| [`MessageReactions.MessageReactions`](../bot/src/main/scala/stelegram/tl/core/messaging/reactions/messages/MessageReactions.scala) | 2 → 2 | recentReactions, topReactors | Separate presence bits. |
| [`MyBoost.MyBoost`](../bot/src/main/scala/stelegram/tl/core/chats/boosts/MyBoost.scala) | 2 → 2 | peer, cooldownUntilDate | Separate presence bits. |
| [`PageBlock.PageBlockPhoto`](../bot/src/main/scala/stelegram/tl/core/messaging/content/rich/pages/PageBlock.scala) | 2 → 0 | url, webpageId | `Link` |
| [`Passkey.Passkey`](../bot/src/main/scala/stelegram/tl/core/platform/identity/security/passkeys/Passkey.scala) | 2 → 2 | softwareEmojiId, lastUsageDate | Separate presence bits. |
| [`PasswordSettings.PasswordSettings`](../bot/src/main/scala/stelegram/tl/namespaces/access/account/passwords/PasswordSettings.scala) | 2 → 2 | email, secureSettings | Separate presence bits. |
| [`PeerColor.PeerColor`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/PeerColor.scala) | 2 → 2 | color, backgroundEmojiId | Separate presence bits. |
| [`PeerColor.PeerColorCollectible`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/PeerColor.scala) | 2 → 2 | darkAccentColor, darkColors | Separate presence bits. |
| [`PhoneCall.PhoneCallDiscarded`](../bot/src/main/scala/stelegram/tl/core/messaging/events/calls/PhoneCall.scala) | 2 → 2 | reason, duration | Separate presence bits. |
| [`PollAnswerVoters.PollAnswerVoters`](../bot/src/main/scala/stelegram/tl/core/messaging/content/polls/answers/PollAnswerVoters.scala) | 2 → 0 | voters, recentVoters | `Totals` |
| [`PremiumGiftCodeOption.PremiumGiftCodeOption`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/settings/PremiumGiftCodeOption.scala) | 2 → 2 | storeProduct, storeQuantity | Separate presence bits. |
| [`PremiumSubscriptionOption.PremiumSubscriptionOption`](../bot/src/main/scala/stelegram/tl/core/commerce/payments/stars/subscriptions/PremiumSubscriptionOption.scala) | 2 → 2 | transaction, storeProduct | Separate presence bits. |
| [`RequestedPeer.RequestedPeerChat`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestedPeer.scala) | 2 → 2 | title, photo | Separate presence bits. |
| [`RequestPeerType.RequestPeerTypeCreateBot`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestPeerType.scala) | 2 → 2 | suggestedName, suggestedUsername | Separate presence bits. |
| [`RequestPeerType.RequestPeerTypeUser`](../bot/src/main/scala/stelegram/tl/core/chats/groups/peers/inputs/RequestPeerType.scala) | 2 → 2 | bot, premium | Separate presence bits. |
| [`SavedStarGifts.SavedStarGifts`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/gifts/collections/SavedStarGifts.scala) | 2 → 2 | chatNotificationsEnabled, nextOffset | Separate presence bits. |
| [`SentCode.SentCode`](../bot/src/main/scala/stelegram/tl/namespaces/access/auth/codes/SentCode.scala) | 2 → 2 | nextType, timeout | Separate presence bits. |
| [`SentCodeType.SentCodeTypeEmailCode`](../bot/src/main/scala/stelegram/tl/namespaces/access/auth/codes/SentCodeType.scala) | 2 → 2 | resetAvailablePeriod, resetPendingDate | Separate presence bits. |
| [`SponsoredPeer.SponsoredPeer`](../bot/src/main/scala/stelegram/tl/core/commerce/promotions/SponsoredPeer.scala) | 2 → 2 | sponsorInfo, additionalInfo | Separate presence bits. |
| [`StarGiftAttribute.StarGiftAttributeOriginalDetails`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/unique/StarGiftAttribute.scala) | 2 → 2 | senderId, message | Separate presence bits. |
| [`StarGiftAuctionAcquiredGift.StarGiftAuctionAcquiredGift`](../bot/src/main/scala/stelegram/tl/core/commerce/gifts/auctions/StarGiftAuctionAcquiredGift.scala) | 2 → 2 | message, giftNum | Separate presence bits. |
| [`StoriesStealthMode.StoriesStealthMode`](../bot/src/main/scala/stelegram/tl/core/media/stories/StoriesStealthMode.scala) | 2 → 2 | activeUntilDate, cooldownUntilDate | Separate presence bits. |
| [`StoryAlbum.StoryAlbum`](../bot/src/main/scala/stelegram/tl/core/media/stories/StoryAlbum.scala) | 2 → 2 | iconPhoto, iconVideo | Separate presence bits. |
| [`SuggestedPost.SuggestedPost`](../bot/src/main/scala/stelegram/tl/core/messaging/messages/posts/SuggestedPost.scala) | 2 → 2 | price, scheduleDate | Separate presence bits. |
| [`TranscribedAudio.TranscribedAudio`](../bot/src/main/scala/stelegram/tl/namespaces/conversations/messages/media/web/TranscribedAudio.scala) | 2 → 0 | trialRemainsNum, trialRemainsUntilDate | `Trial` |
| [`Update.UpdateBotCallbackQuery`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 0 | data, gameShortName | `Payload` |
| [`Update.UpdateBotInlineQuery`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | geo, peerType | Separate presence bits. |
| [`Update.UpdateBotInlineSend`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | geo, msgId | Separate presence bits. |
| [`Update.UpdateBotPrecheckoutQuery`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | info, shippingOptionId | Separate presence bits. |
| [`Update.UpdateBusinessBotCallbackQuery`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | replyToMessage, data | Separate presence bits. |
| [`Update.UpdateChannelReadMessagesContents`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | topMsgId, savedPeerId | Separate presence bits. |
| [`Update.UpdateDraftMessage`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | topMsgId, savedPeerId | Separate presence bits. |
| [`Update.UpdateInlineBotCallbackQuery`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 0 | data, gameShortName | `Payload` |
| [`Update.UpdateMessageReactions`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | topMsgId, savedPeerId | Separate presence bits. |
| [`Update.UpdatePinnedDialogs`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | folderId, order | Separate presence bits. |
| [`Update.UpdateReadChannelDiscussionInbox`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 0 | broadcastId, broadcastPost | `Broadcast` |
| [`Update.UpdateReadHistoryInbox`](../bot/src/main/scala/stelegram/tl/core/platform/updates/Update.scala) | 2 → 2 | folderId, topMsgId | Separate presence bits. |
| [`ValidatedRequestedInfo.ValidatedRequestedInfo`](../bot/src/main/scala/stelegram/tl/namespaces/services/payments/checkout/ValidatedRequestedInfo.scala) | 2 → 2 | id, shippingOptions | Separate presence bits. |
| [`WebPageAttribute.WebPageAttributeTheme`](../bot/src/main/scala/stelegram/tl/core/media/assets/files/web/WebPageAttribute.scala) | 2 → 2 | documents, settings | Separate presence bits. |

### Mini Apps

| Declaration | Before → after | Original optional fields | Decision |
| --- | ---: | --- | --- |
| [`ThemeParams`](../mini-app/src/main/scala/stelegram/miniapp/interface/layout/ThemeParams.scala) | 15 → 15 | bgColor, textColor, hintColor, linkColor, buttonColor, buttonTextColor, secondaryBgColor, headerBgColor, bottomBarBgColor, accentTextColor, sectionBgColor, sectionHeaderTextColor, sectionSeparatorColor, subtitleTextColor, destructiveTextColor | Independent client preferences, appearance or content. |
| [`WebAppInitData`](../mini-app/src/main/scala/stelegram/miniapp/session/launch/WebAppInitData.scala) | 9 → 4 | queryId, chatJoinRequestQueryId, user, receiver, chat, chatType, chatInstance, startParam, canSendAfter | `Launch` |
| [`BottomButtonParams`](../mini-app/src/main/scala/stelegram/miniapp/interface/buttons/BottomButtonParams.scala) | 8 → 8 | iconCustomEmojiId, text, color, textColor, isVisible, isActive, hasShineEffect, position | Independent client preferences, appearance or content. |
| [`WebAppUser`](../mini-app/src/main/scala/stelegram/miniapp/session/users/WebAppUser.scala) | 8 → 8 | isBot, lastName, username, languageCode, isPremium, addedToAttachmentMenu, allowsWriteToPm, photoUrl | Identity metadata depends on permissions and availability. |
| [`LocationData`](../mini-app/src/main/scala/stelegram/miniapp/device/location/LocationData.scala) | 7 → 7 | altitude, course, speed, horizontalAccuracy, verticalAccuracy, courseAccuracy, speedAccuracy | Independent address components or sensor readings. |
| [`PopupButton`](../mini-app/src/main/scala/stelegram/miniapp/interface/prompts/PopupButton.scala) | 3 → 1 | id, type, text | `Kind` |
| [`DeviceOrientationStartParams`](../mini-app/src/main/scala/stelegram/miniapp/device/motion/DeviceOrientationStartParams.scala) | 2 → 2 | refreshRate, needAbsolute | Independent client preferences, appearance or content. |
| [`PopupParams`](../mini-app/src/main/scala/stelegram/miniapp/interface/prompts/PopupParams.scala) | 2 → 2 | title, buttons | Independent client preferences, appearance or content. |
| [`StoryShareParams`](../mini-app/src/main/scala/stelegram/miniapp/sharing/stories/StoryShareParams.scala) | 2 → 2 | text, widgetLink | Independent client preferences, appearance or content. |
| [`WebAppChat`](../mini-app/src/main/scala/stelegram/miniapp/session/users/WebAppChat.scala) | 2 → 2 | username, photoUrl | Identity metadata depends on permissions and availability. |

## Repeat scan

The repeat scan returned **498 declarations**. It includes 352 of the original declarations, 43 new variant payloads and 103 new private codec records. The four original private records are still in the inventory. The higher raw count reflects the split between typed public values and Telegram’s flat JSON.

### Variant payloads

The remaining optional fields inside each variant carry independently available details, such as a live location’s heading and proximity radius. The values that select the variant are already fixed.

| Declaration | Optional fields |
| --- | --- |
| [`PromoteChatMemberRequest.Scope.Channel`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/PromoteChatMemberRequest.scala) | canPostMessages, canEditMessages, canManageDirectMessages |
| [`PromoteChatMemberRequest.Scope.Group`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/PromoteChatMemberRequest.scala) | canPinMessages, canManageTopics, canManageTags |
| [`SendPollRequest.Kind.Quiz`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendPollRequest.scala) | explanation, explanationMedia |
| [`SendLocationRequest.Tracking.Live`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendLocationRequest.scala) | heading, proximityAlertRadius |
| [`Chat.Kind.Private`](../bot/src/main/scala/stelegram/bot/chats/groups/Chat.scala) | firstName, lastName, username |
| [`Chat.Kind.Supergroup`](../bot/src/main/scala/stelegram/bot/chats/groups/Chat.scala) | title, username, isForum, isDirectMessages |
| [`Chat.Kind.Channel`](../bot/src/main/scala/stelegram/bot/chats/groups/Chat.scala) | title, username |
| [`ChatFullInfo.Kind.Private`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | firstName, lastName, username, birthdate, businessIntro, businessLocation, businessOpeningHours, personalChat, bio, hasPrivateForwards, hasRestrictedVoiceAndVideoMessages, rating, firstProfileAudio, tonWalletCard |
| [`ChatFullInfo.Kind.Group`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | title, description, inviteLink, permissions |
| [`ChatFullInfo.Kind.Supergroup`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | title, username, isForum, isDirectMessages, description, inviteLink, linkedChatId, permissions, parentChat, joinToSendMessages, joinByRequest, slowModeDelay, unrestrictBoostCount, hasAggressiveAntiSpamEnabled, stickerSetName, customEmojiStickerSetName, location |
| [`ChatFullInfo.Kind.Channel`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) | title, username, description, inviteLink, linkedChatId, canSendPaidMedia |
| [`ChatAdministratorRights.Scope.Channel`](../bot/src/main/scala/stelegram/bot/chats/members/permissions/ChatAdministratorRights.scala) | canPostMessages, canEditMessages, canManageDirectMessages |
| [`ChatAdministratorRights.Scope.Group`](../bot/src/main/scala/stelegram/bot/chats/members/permissions/ChatAdministratorRights.scala) | canPinMessages, canManageTopics, canManageTags |
| [`ChatMemberAdministrator.Scope.Channel`](../bot/src/main/scala/stelegram/bot/chats/members/roles/ChatMemberAdministrator.scala) | canPostMessages, canEditMessages, canManageDirectMessages |
| [`ChatMemberAdministrator.Scope.Group`](../bot/src/main/scala/stelegram/bot/chats/members/roles/ChatMemberAdministrator.scala) | canPinMessages, canManageTopics, canManageTags |
| [`TransactionPartnerUser.Kind.InvoicePayment`](../bot/src/main/scala/stelegram/bot/commerce/payments/partners/TransactionPartnerUser.scala) | invoicePayload, subscriptionPeriod, affiliate |
| [`TransactionPartnerUser.Kind.PaidMediaPayment`](../bot/src/main/scala/stelegram/bot/commerce/payments/partners/TransactionPartnerUser.scala) | paidMediaPayload, affiliate |
| [`Sticker.Kind.CustomEmoji`](../bot/src/main/scala/stelegram/bot/media/assets/stickers/Sticker.scala) | customEmojiId, needsRepainting |
| [`Location.Tracking.Live`](../bot/src/main/scala/stelegram/bot/media/places/Location.scala) | heading, proximityAlertRadius |
| [`InputInvoiceMessageContent.Photo.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputInvoiceMessageContent.scala) | photoSize, photoWidth, photoHeight |
| [`InputLocationMessageContent.Tracking.Live`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/places/InputLocationMessageContent.scala) | heading, proximityAlertRadius |
| [`InlineQueryResultArticle.Thumbnail.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/InlineQueryResultArticle.scala) | thumbnailWidth, thumbnailHeight |
| [`InlineQueryResultDocument.Thumbnail.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultDocument.scala) | thumbnailWidth, thumbnailHeight |
| [`InlineQueryResultContact.Thumbnail.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultContact.scala) | thumbnailWidth, thumbnailHeight |
| [`InlineQueryResultLocation.Tracking.Live`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultLocation.scala) | heading, proximityAlertRadius |
| [`InlineQueryResultLocation.Thumbnail.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultLocation.scala) | thumbnailWidth, thumbnailHeight |
| [`InlineQueryResultVenue.Thumbnail.Image`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultVenue.scala) | thumbnailWidth, thumbnailHeight |
| [`Poll.Kind.Quiz`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/Poll.scala) | correctOptionIds, explanation, explanationMedia |
| [`EphemeralMessageParameters.Target.Callback`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/EphemeralMessageParameters.scala) | receiverUserId, replaceCallbackQueryMessage |
| [`ExternalReplyInfo.Content.Animation`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ExternalReplyInfo.scala) | document, hasMediaSpoiler |
| [`ExternalReplyInfo.Content.LivePhoto`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ExternalReplyInfo.scala) | photo, hasMediaSpoiler |
| [`BotInlineMessage.BotInlineMessageMediaGeo.Tracking.Live`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/BotInlineMessage.scala) | heading, proximityNotificationRadius |
| [`InputBotInlineMessage.InputBotInlineMessageMediaGeo.Tracking.Live`](../bot/src/main/scala/stelegram/tl/core/messaging/content/inline/queries/inputs/InputBotInlineMessage.scala) | heading, proximityNotificationRadius |
| [`InputReplyTo.InputReplyToMessage.Quotation.Text`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/replies/InputReplyTo.scala) | quoteEntities, quoteOffset |
| [`MessageReplyHeader.MessageReplyHeader.Quotation.Text`](../bot/src/main/scala/stelegram/tl/core/messaging/routing/replies/MessageReplyHeader.scala) | quoteEntities, quoteOffset |
| [`InputSecureValue.InputSecureValue.Element.Passport`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/InputSecureValue.scala) | selfie, translation |
| [`InputSecureValue.InputSecureValue.Element.InternalPassport`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/InputSecureValue.scala) | selfie, translation |
| [`InputSecureValue.InputSecureValue.Element.IdentityCard`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/InputSecureValue.scala) | selfie, translation |
| [`InputSecureValue.InputSecureValue.Element.DriverLicense`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/InputSecureValue.scala) | selfie, translation |
| [`SecureValue.SecureValue.Element.Passport`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/SecureValue.scala) | selfie, translation |
| [`SecureValue.SecureValue.Element.InternalPassport`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/SecureValue.scala) | selfie, translation |
| [`SecureValue.SecureValue.Element.IdentityCard`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/SecureValue.scala) | selfie, translation |
| [`SecureValue.SecureValue.Element.DriverLicense`](../bot/src/main/scala/stelegram/tl/core/platform/identity/passport/SecureValue.scala) | selfie, translation |

### New private codec records

These generated records mirror the Telegram fields before or after enum conversion. They are private to the companion and excluded from public constructors.

#### Bot API objects codecs

- [`ChatBoostSourceGiveaway.Wire`](../bot/src/main/scala/stelegram/bot/chats/boosts/sources/ChatBoostSourceGiveaway.scala) (3)
- [`Chat.Wire`](../bot/src/main/scala/stelegram/bot/chats/groups/Chat.scala) (6)
- [`ChatFullInfo.Wire`](../bot/src/main/scala/stelegram/bot/chats/groups/ChatFullInfo.scala) (49)
- [`ChatMemberUpdated.Wire`](../bot/src/main/scala/stelegram/bot/chats/members/ChatMemberUpdated.scala) (3)
- [`ChatInviteLink.Wire`](../bot/src/main/scala/stelegram/bot/chats/members/invitations/ChatInviteLink.scala) (6)
- [`ChatAdministratorRights.Wire`](../bot/src/main/scala/stelegram/bot/chats/members/permissions/ChatAdministratorRights.scala) (6)
- [`ChatMemberAdministrator.Wire`](../bot/src/main/scala/stelegram/bot/chats/members/roles/ChatMemberAdministrator.scala) (7)
- [`Gift.Wire`](../bot/src/main/scala/stelegram/bot/commerce/gifts/Gift.scala) (10)
- [`UniqueGiftInfo.Wire`](../bot/src/main/scala/stelegram/bot/commerce/gifts/unique/UniqueGiftInfo.scala) (7)
- [`SuccessfulPayment.Wire`](../bot/src/main/scala/stelegram/bot/commerce/payments/SuccessfulPayment.scala) (5)
- [`Giveaway.Wire`](../bot/src/main/scala/stelegram/bot/commerce/promotions/Giveaway.scala) (5)
- [`GiveawayWinners.Wire`](../bot/src/main/scala/stelegram/bot/commerce/promotions/GiveawayWinners.scala) (7)
- [`Sticker.Wire`](../bot/src/main/scala/stelegram/bot/media/assets/stickers/Sticker.scala) (8)
- [`InputMediaAudio.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaAudio.scala) (6)
- [`InputMediaDocument.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaDocument.scala) (4)
- [`InputMediaVoiceNote.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/InputMediaVoiceNote.scala) (3)
- [`InputMediaAnimation.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaAnimation.scala) (8)
- [`InputMediaLivePhoto.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaLivePhoto.scala) (4)
- [`InputMediaPhoto.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaPhoto.scala) (4)
- [`InputMediaVideo.Wire`](../bot/src/main/scala/stelegram/bot/media/inputs/visual/InputMediaVideo.scala) (11)
- [`Location.Wire`](../bot/src/main/scala/stelegram/bot/media/places/Location.scala) (4)
- [`InlineQueryResultCachedAudio.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedAudio.scala) (4)
- [`InlineQueryResultCachedDocument.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedDocument.scala) (5)
- [`InlineQueryResultCachedVoice.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/InlineQueryResultCachedVoice.scala) (4)
- [`InlineQueryResultCachedGif.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedGif.scala) (6)
- [`InlineQueryResultCachedMpeg4Gif.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedMpeg4Gif.scala) (6)
- [`InlineQueryResultCachedPhoto.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedPhoto.scala) (7)
- [`InlineQueryResultCachedVideo.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/cached/visual/InlineQueryResultCachedVideo.scala) (6)
- [`InputInvoiceMessageContent.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputInvoiceMessageContent.scala) (14)
- [`InputSharedWidgetMessageContent.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputSharedWidgetMessageContent.scala) (4)
- [`InputTextMessageContent.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputTextMessageContent.scala) (2)
- [`InputWidgetMessageContent.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/InputWidgetMessageContent.scala) (9)
- [`InputLocationMessageContent.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/inputs/places/InputLocationMessageContent.scala) (4)
- [`CallbackQuery.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/queries/CallbackQuery.scala) (4)
- [`InlineQueryResultArticle.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/InlineQueryResultArticle.scala) (6)
- [`InlineQueryResultAudio.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultAudio.scala) (6)
- [`InlineQueryResultDocument.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultDocument.scala) (8)
- [`InlineQueryResultVoice.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/files/InlineQueryResultVoice.scala) (5)
- [`InlineQueryResultContact.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultContact.scala) (7)
- [`InlineQueryResultLocation.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultLocation.scala) (9)
- [`InlineQueryResultVenue.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/places/InlineQueryResultVenue.scala) (9)
- [`InlineQueryResultGif.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultGif.scala) (10)
- [`InlineQueryResultMpeg4Gif.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultMpeg4Gif.scala) (10)
- [`InlineQueryResultPhoto.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultPhoto.scala) (9)
- [`InlineQueryResultVideo.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/inline/results/visual/InlineQueryResultVideo.scala) (9)
- [`InlineKeyboardButton.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/inline/InlineKeyboardButton.scala) (13)
- [`KeyboardButtonRequestChat.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/keyboards/requests/KeyboardButtonRequestChat.scala) (9)
- [`Poll.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/Poll.scala) (7)
- [`PollAnswer.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/answers/PollAnswer.scala) (2)
- [`PollMedia.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/media/PollMedia.scala) (10)
- [`InputPollOption.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/options/InputPollOption.scala) (2)
- [`PollOption.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/polls/options/PollOption.scala) (4)
- [`RichBlockListItem.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/blocks/structures/RichBlockListItem.scala) (4)
- [`InputRichBlockListItem.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/input/structures/InputRichBlockListItem.scala) (4)
- [`InputRichMessage.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/messages/InputRichMessage.scala) (5)
- [`RichMessageButton.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/rich/messages/RichMessageButton.scala) (10)
- [`ChecklistTask.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/tasks/ChecklistTask.scala) (3)
- [`InputChecklist.Wire`](../bot/src/main/scala/stelegram/bot/messaging/content/tasks/InputChecklist.scala) (3)
- [`WriteAccessAllowed.Wire`](../bot/src/main/scala/stelegram/bot/messaging/events/WriteAccessAllowed.scala) (4)
- [`LinkPreviewOptions.Wire`](../bot/src/main/scala/stelegram/bot/messaging/messages/entities/LinkPreviewOptions.scala) (5)
- [`MessageEntity.Wire`](../bot/src/main/scala/stelegram/bot/messaging/messages/entities/MessageEntity.scala) (6)
- [`SuggestedPostPaid.Wire`](../bot/src/main/scala/stelegram/bot/messaging/messages/posts/payments/SuggestedPostPaid.scala) (3)
- [`MessageReactionUpdated.Wire`](../bot/src/main/scala/stelegram/bot/messaging/reactions/MessageReactionUpdated.scala) (2)
- [`EphemeralMessageParameters.Wire`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/EphemeralMessageParameters.scala) (3)
- [`ExternalReplyInfo.Wire`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ExternalReplyInfo.scala) (26)
- [`ReplyParameters.Wire`](../bot/src/main/scala/stelegram/bot/messaging/routing/replies/ReplyParameters.scala) (9)
- [`WidgetQuery.Wire`](../bot/src/main/scala/stelegram/bot/platform/apps/widgets/WidgetQuery.scala) (5)
- [`WidgetQueryWallet.Wire`](../bot/src/main/scala/stelegram/bot/platform/apps/widgets/WidgetQueryWallet.scala) (2)
- [`EncryptedPassportElement.Wire`](../bot/src/main/scala/stelegram/bot/platform/identity/passport/EncryptedPassportElement.scala) (6)

#### Method requests codecs

- [`GiftPremiumSubscriptionRequest.Wire`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/purchases/GiftPremiumSubscriptionRequest.scala) (2)
- [`SendGiftRequest.Wire`](../api/src/main/scala/stelegram/api/accounts/commerce/gifts/domain/requests/purchases/SendGiftRequest.scala) (5)
- [`EditStoryRequest.Wire`](../api/src/main/scala/stelegram/api/accounts/profiles/stories/domain/requests/EditStoryRequest.scala) (2)
- [`PostStoryRequest.Wire`](../api/src/main/scala/stelegram/api/accounts/profiles/stories/domain/requests/PostStoryRequest.scala) (4)
- [`SetUserEmojiStatusRequest.Wire`](../api/src/main/scala/stelegram/api/accounts/profiles/users/domain/requests/SetUserEmojiStatusRequest.scala) (2)
- [`CreateChatInviteLinkRequest.Wire`](../api/src/main/scala/stelegram/api/community/access/invites/domain/requests/CreateChatInviteLinkRequest.scala) (4)
- [`EditChatInviteLinkRequest.Wire`](../api/src/main/scala/stelegram/api/community/access/invites/domain/requests/EditChatInviteLinkRequest.scala) (4)
- [`VerifyChatRequest.Wire`](../api/src/main/scala/stelegram/api/community/access/verification/domain/requests/VerifyChatRequest.scala) (2)
- [`VerifyUserRequest.Wire`](../api/src/main/scala/stelegram/api/community/access/verification/domain/requests/VerifyUserRequest.scala) (2)
- [`PromoteChatMemberRequest.Wire`](../api/src/main/scala/stelegram/api/community/management/moderation/domain/requests/PromoteChatMemberRequest.scala) (18)
- [`CopyMessageRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/CopyMessageRequest.scala) (13)
- [`CopyMessagesRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/CopyMessagesRequest.scala) (5)
- [`ForwardMessageRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/ForwardMessageRequest.scala) (7)
- [`ForwardMessagesRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/forwarding/domain/requests/ForwardMessagesRequest.scala) (4)
- [`SendDiceRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendDiceRequest.scala) (11)
- [`SendPollRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/interactive/domain/requests/SendPollRequest.scala) (27)
- [`SendContactRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendContactRequest.scala) (14)
- [`SendLocationRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendLocationRequest.scala) (16)
- [`SendVenueRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/location/domain/requests/SendVenueRequest.scala) (16)
- [`SendAudioRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendAudioRequest.scala) (18)
- [`SendDocumentRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendDocumentRequest.scala) (16)
- [`SendMediaGroupRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendMediaGroupRequest.scala) (8)
- [`SendPaidMediaRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendPaidMediaRequest.scala) (13)
- [`SendVoiceRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/SendVoiceRequest.scala) (15)
- [`SendAnimationRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendAnimationRequest.scala) (20)
- [`SendLivePhotoRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendLivePhotoRequest.scala) (16)
- [`SendPhotoRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendPhotoRequest.scala) (16)
- [`SendVideoNoteRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendVideoNoteRequest.scala) (15)
- [`SendVideoRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/media/domain/requests/visual/SendVideoRequest.scala) (23)
- [`SendMessageRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/delivery/text/domain/requests/SendMessageRequest.scala) (14)
- [`SendMessageDraftRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/interactions/chatactions/domain/requests/SendMessageDraftRequest.scala) (5)
- [`UnpinChatMessageRequest.Wire`](../api/src/main/scala/stelegram/api/messaging/interactions/pinnedmessages/domain/requests/UnpinChatMessageRequest.scala) (2)
- [`SendSharedWidgetRequest.Wire`](../api/src/main/scala/stelegram/api/platform/integrations/widgets/domain/requests/SendSharedWidgetRequest.scala) (11)
- [`SendWidgetRequest.Wire`](../api/src/main/scala/stelegram/api/platform/integrations/widgets/domain/requests/SendWidgetRequest.scala) (16)
