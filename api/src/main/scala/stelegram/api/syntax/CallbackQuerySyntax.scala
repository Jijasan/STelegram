package stelegram.api.syntax

import stelegram.api.messaging.interactions.queries.QueriesService
import stelegram.api.messaging.interactions.queries.domain.requests.AnswerCallbackQueryRequest
import stelegram.api.messaging.interactions.queries.domain.responses.AnswerCallbackQueryResponse
import stelegram.bot.CallbackQuery
import stelegram.types.Text

extension (query: CallbackQuery)
  def answer[F[_]: QueriesService]: F[AnswerCallbackQueryResponse] =
    QueriesService[F].answerCallbackQuery(AnswerCallbackQueryRequest(query.id))

  def answer[F[_]: QueriesService](text: Text): F[AnswerCallbackQueryResponse] =
    QueriesService[F].answerCallbackQuery(AnswerCallbackQueryRequest(query.id, text = Some(text)))
