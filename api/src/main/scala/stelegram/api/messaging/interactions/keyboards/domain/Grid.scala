package stelegram.api.messaging.interactions.keyboards.domain

import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError

private[domain] object Grid:
  def apply[T, K, R](items: IterableOnce[T], width: Int)(
    button: T => K
  )(row: (K, Vector[K]) => R): Either[LayoutError, Vector[R]] =
    Either.cond(width > 0, items.iterator.map(button).grouped(width).map { group =>
      row(group.head, group.tail.toVector)
    }.toVector, LayoutError.InvalidWidth(width))
