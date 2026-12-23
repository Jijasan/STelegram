package stelegram.polling.syntax

import cats.{Applicative, Monad}
import cats.mtl.Ask
import stelegram.bot.{Update, UpdateEvent}
import stelegram.polling.{BotInfo, UpdateHandler}
import stelegram.types.UserId

private def sentBy(id: UserId)(update: Update): Boolean =
  update.event.exists {
    case event: UpdateEvent.WithMessage => event.message.sender.user.exists(_.id == id)
    case _ => false
  }

extension [F[_]: Applicative](handler: UpdateHandler[F])

  /** Skip updates without a message from this user. */
  def onlyFrom(id: UserId): UpdateHandler[F] =
    handler.filter(sentBy(id))

  /** Pass through updates with no sender, including non-message updates. */
  def exceptFrom(id: UserId): UpdateHandler[F] =
    handler.filterNot(sentBy(id))

extension [F[_]: Monad](handler: UpdateHandler[F])

  /** Skip the current bot's messages, leaving messages from other bots untouched. */
  def ignoreSelf(using bot: Ask[F, BotInfo]): UpdateHandler[F] =
    UpdateHandler.eval(bot.reader(info => handler.exceptFrom(UserId(info.id.value))))
