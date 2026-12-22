package stelegram.polling

import cats.data.ReaderT
import stelegram.bot.BotFullInfo

/** The complete getMe result shared by one running bot. */
type BotInfo = BotFullInfo
type BotF[F[_]] = [A] =>> ReaderT[F, BotInfo, A]
