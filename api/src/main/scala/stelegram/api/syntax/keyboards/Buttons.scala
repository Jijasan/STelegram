package stelegram.api.syntax.keyboards

import stelegram.{bot, types as nt}

object Buttons:
  extension (label: nt.Text)
    def callback[A: CallbackCodec](action: A): Key[A] = Key.callback(label, action)
    def url(target: nt.Url): Key[Nothing] = Key.url(label, target)
    def copyText(value: nt.Text): Key[Nothing] = Key.copyText(label, value)
    def login(target: bot.LoginUrl): Key[Nothing] = Key.login(label, target)
    def webApp(app: bot.WebAppInfo): Key[Nothing] = Key.webApp(label, app)
    def switchInline(query: nt.SwitchInlineQuery): Key[Nothing] = Key.switchInline(label, query)
    def switchInlineHere(query: nt.SwitchInlineQueryCurrentChat): Key[Nothing] = Key.switchInlineHere(label, query)
    def switchInlineChosen(target: bot.SwitchInlineQueryChosenChat): Key[Nothing] = Key.switchInlineChosen(label, target)
    def disabled(settings: bot.DisabledButton): Key[Nothing] = Key.disabled(label, settings)

    def requestContact: bot.KeyboardButton = bot.KeyboardButton.RequestContact(label)

    def requestLocation: bot.KeyboardButton = bot.KeyboardButton.RequestLocation(label)

    def requestPoll: bot.KeyboardButton = bot.KeyboardButton.RequestPoll(label)

    def requestPoll(kind: bot.KeyboardButtonPollType): bot.KeyboardButton =
      bot.KeyboardButton.RequestPoll(label, kind)

    def requestUsers(users: bot.KeyboardButtonRequestUsers): bot.KeyboardButton =
      bot.KeyboardButton.RequestUsers(label, users)

    def requestChat(chat: bot.KeyboardButtonRequestChat): bot.KeyboardButton =
      bot.KeyboardButton.RequestChat(label, chat)

    def requestManagedBot(settings: bot.KeyboardButtonRequestManagedBot): bot.KeyboardButton =
      bot.KeyboardButton.RequestManagedBot(label, settings)

    def requestWebApp(app: bot.WebAppInfo): bot.KeyboardButton = bot.KeyboardButton.WebApp(label, app)
