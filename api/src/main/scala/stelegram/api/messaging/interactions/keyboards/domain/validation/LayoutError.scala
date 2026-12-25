package stelegram.api.messaging.interactions.keyboards.domain.validation

enum LayoutError:
  case InvalidWidth(actual: Int)
  case CallbackSize(actualBytes: Int)
  case CopyTextLength(actualCodePoints: Int)
  case PlaceholderLength(actualCodePoints: Int)

  /** Zero-based position in the final keyboard. */
  case AtButton(row: Int, column: Int, cause: LayoutError)

  def message: String = this match
    case InvalidWidth(n) => s"Keyboard width must be positive, got $n"
    case CallbackSize(n) => s"callback_data must be 1–64 UTF-8 bytes, got $n"
    case CopyTextLength(n) => s"Clipboard text must be 1–256 characters, got $n"
    case PlaceholderLength(n) => s"Keyboard placeholder must be 1–64 characters, got $n"
    case AtButton(r, c, error) => s"Button ($r, $c): ${error.message}"

  def toException: IllegalArgumentException = new IllegalArgumentException(message)
