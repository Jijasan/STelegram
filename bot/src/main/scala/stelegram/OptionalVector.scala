package stelegram

import io.circe.{Decoder, Encoder}

/** Used only in companions where an absent collection means an empty collection. */
private[stelegram] object OptionalVector:
  def decoder[A: Decoder]: Decoder[Vector[A]] =
    Decoder.decodeOption(using Decoder.decodeVector[A]).map(_.getOrElse(Vector.empty))

  def encoder[A: Encoder]: Encoder[Vector[A]] =
    Encoder.encodeOption(using Encoder.encodeVector[A]).contramap(values => Option.when(values.nonEmpty)(values))
