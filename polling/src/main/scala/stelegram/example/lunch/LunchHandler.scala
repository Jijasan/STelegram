package stelegram.example.lunch

import cats.MonadThrow
import cats.effect.Ref
import cats.syntax.all.*
import stelegram.{bot, types as nt}
import stelegram.api.messaging.delivery.interactive.InteractiveService
import stelegram.api.messaging.delivery.text.TextService
import stelegram.api.messaging.interactions.queries.QueriesService
import stelegram.api.syntax.*
import stelegram.polling.{BotF, UpdateHandler}
import stelegram.polling.syntax.*

object LunchHandler:
  enum LunchAction derives CallbackCodec:
    case Vote, Quiz, Menu

  // A reply keyboard sends the button label as a message, or opens a Telegram picker.
  private val menuLabel = nt.Text("Lunch menu")
  private val hideLabel = nt.Text("Hide keyboard")
  private val shortcuts = replyKeyboard
    .row(bot.KeyboardButton(menuLabel).withStyle(bot.KeyboardButton.Style.Primary), hideLabel)
    .row(nt.Text("Create my own poll").requestPoll)
    .row(nt.Text("Share location").requestLocation, nt.Text("Share phone").requestContact)
    .resized.oneTime.placeholder(nt.InputFieldPlaceholder("Tap Lunch menu"))

  // Only the label is visible. The first button sends LunchAction:Vote to the bot.
  private val choices = keyboard
    .row(nt.Text("Vote on lunch").callback(LunchAction.Vote), nt.Text("Food quiz").callback(LunchAction.Quiz))
    .row(nt.Text("Copy /start").copyText(nt.Text("/start")), nt.Text("Bot API").url(nt.Url("https://core.telegram.org/bots/api")))

  private val back = keyboard.row(nt.Text("Back to menu").callback(LunchAction.Menu))

  private val lunch = poll(nt.Question("What would you eat? Pick all that apply."),
    nt.Text("Pizza"), nt.Text("Soup"), nt.Text("Salad")
  ).publicVotes.multipleAnswers.openFor(nt.OpenPeriod(60)).withKeyboard(back)

  private val quiz = poll.quiz(
    nt.Question("Which two are fruits in botany?"),
    nt.Explanation("Tomatoes and cucumbers develop from flowers. A carrot is a root."),
    nt.Text("Tomato").correct, nt.Text("Carrot"), nt.Text("Cucumber").correct
  ).shuffle.openFor(nt.OpenPeriod(60)).withKeyboard(back)

  private def menu[F[_]: {MonadThrow, TextService}](message: bot.MessageContent): F[Unit] =
    message.reply[F](bold"Choose a lunch activity" +
      tg"\nTap Vote on lunch or Food quiz. Watch the popup for the action the bot received.", choices).void

  private def shortcutsFor[F[_]: {MonadThrow, TextService}](message: bot.MessageContent): F[Unit] =
    message.reply[F](tg"Tap " + bold"Lunch menu" +
      tg" below. Telegram will send those words as a message. Sharing a phone or location is optional.", shortcuts).void

  private val incoming = UpdateHandler.onMessage.filter(_.chat.kind.isInstanceOf[bot.Chat.Kind.Private])

  def routes[F[_]: MonadThrow](open: Ref[BotF[F], PollReplies.Open])(using
    TextService[BotF[F]], QueriesService[BotF[F]], InteractiveService[BotF[F]]
  ): UpdateHandler[BotF[F]] =
    val receipts = new PollReplies(open)
    val start = incoming.botCommand[F](nt.Command("start"))(shortcutsFor[BotF[F]](_))
    val unknown = UpdateHandler.onCallbackQuery[BotF[F]](_.answer(nt.Text("Old button. Send /start.")).void)
    UpdateHandler.first(start, messages[BotF[F]], clicks(receipts), unknown, receipts.answers, receipts.closed).ignoreSelf

  private def messages[F[_]: {MonadThrow, TextService}]: UpdateHandler[F] =
    incoming.noCommand[F] { message =>
      message.content match
        case bot.MessageContent.Text(`menuLabel`, _, _) => menu(message)
        case bot.MessageContent.Text(`hideLabel`, _, _) =>
          message.reply(tg"Keyboard hidden. Send /start to bring it back.", replyKeyboard.remove).void
        case bot.MessageContent.Poll(_) =>
          message.reply(tg"That poll belongs to you. Try one created by the bot.", choices).void

        // Keep shared data out of both the response and its reply preview.
        case bot.MessageContent.Location(_) =>
          message.chat.sendMessage(tg"Received a location. This demo discards it. Choose a lunch activity.", choices).void
        case bot.MessageContent.Contact(_) =>
          message.chat.sendMessage(tg"Received a contact. This demo discards it. Choose a lunch activity.", choices).void
        case _ => shortcutsFor(message)
    }

  private def clicks[F[_]: {MonadThrow, InteractiveService, QueriesService, TextService}](
    receipts: PollReplies[F]
  ): UpdateHandler[F] =

    // Decode the same enum used to build the buttons. Answering dismisses Telegram's spinner.
    val actions = UpdateHandler.onCallbackQuery.decode[LunchAction]
    actions[F] { (query, action) =>
      query.origin match
        case bot.CallbackQuery.Origin.Chat(source: bot.MessageContent) if source.chat.kind.isInstanceOf[bot.Chat.Kind.Private] =>
          query.answer(nt.Text(s"Received LunchAction.$action")) *> (action match
            case LunchAction.Vote => source.reply(lunch).flatMap(receipts.remember)
            case LunchAction.Quiz => source.chat.sendPoll(quiz).flatMap(receipts.remember)
            case LunchAction.Menu => menu(source)
          )
        case _ => query.answer(nt.Text("Send /start in a private chat.")).void
    }
