package stelegram.api.messaging.interactions.keyboards.domain.callback

import scala.compiletime.{constValue, constValueTuple, erasedValue, summonInline}
import scala.deriving.Mirror
import stelegram.types as nt

/** A button's wire format. Returning None declines the update so another handler can try it. */
trait CallbackCodec[A]:
  def encode(action: A): nt.CallbackData
  def decode(data: nt.Data): Option[A]

object CallbackCodec:
  def instance[A](write: A => nt.CallbackData)(read: nt.Data => Option[A]): CallbackCodec[A] =
    new CallbackCodec[A]:
      def encode(action: A): nt.CallbackData = write(action)
      def decode(data: nt.Data): Option[A] = read(data)

  given CallbackCodec[nt.CallbackData] =
    instance[nt.CallbackData](identity)(data => Some(nt.CallbackData(data.value)))

  /** For enums with parameterless cases. Use instance for stable versioned tags or payloads. */
  inline def derived[A](using mirror: Mirror.SumOf[A]): CallbackCodec[A] =
    val prefix = constValue[mirror.MirroredLabel] + ":"
    val tags = constValueTuple[mirror.MirroredElemLabels].toList.map(prefix + _).toVector
    val actions = tags.zip(singletons[A, mirror.MirroredElemTypes]).toMap
    instance[A](a => nt.CallbackData(tags(mirror.ordinal(a))))(data => actions.get(data.value))

  private inline def singletons[A, Cases <: Tuple]: List[A] =
    inline erasedValue[Cases] match
      case _: EmptyTuple => Nil
      case _: (head *: tail) =>
        summonInline[head <:< A](summonInline[ValueOf[head]].value) :: singletons[A, tail]
