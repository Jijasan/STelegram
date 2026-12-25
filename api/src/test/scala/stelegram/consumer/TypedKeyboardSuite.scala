package stelegram.consumer

import munit.CatsEffectSuite
import scala.compiletime.testing.typeChecks
import stelegram.api.messaging.delivery.text.domain.requests.SendMessageRequest
import stelegram.api.syntax.*
import stelegram.bot
import stelegram.types.{Key as _, Left as _, Option as _, Other as _, *}

class TypedKeyboardSuite extends CatsEffectSuite:
  private enum Action:
    case Yes, No, Back
    case Pick(id: Int)

  private given codec: CallbackCodec[Action] = CallbackCodec.instance[Action]({
    case Action.Yes => CallbackData("v1:y")
    case Action.No => CallbackData("v1:n")
    case Action.Back => CallbackData("v1:b")
    case Action.Pick(id) => CallbackData(s"v1:p:$id")
  }) { data =>
    data.value match
      case "v1:y" => Some(Action.Yes)
      case "v1:n" => Some(Action.No)
      case "v1:b" => Some(Action.Back)
      case s"v1:p:$id" => id.toIntOption.map(Action.Pick.apply)
      case _ => None
  }

  private enum Other derives CallbackCodec:
    case Cancel

  private val menu = keyboard.of[Action]
  private val yes = Text("Yes").callback(Action.Yes)
  private val no = Text("No").callback(Action.No)
  private val back = Text("Back").callback(Action.Back)
  private val alien = Text("Cancel").callback(Other.Cancel)
  private val help: Key[Nothing] = Text("Help").url(Url("https://example.org"))
  private val contact: ReplyKey = Text("Contact").requestContact
  private val request = SendMessageRequest(Text("Choose"))

  private def itemButton(id: Int) = Text(id.toString).callback(Action.Pick(id))

  test("public grammar fixes the protocol and rejects empty or mixed layouts") {
    assert(typeChecks("menu(row(yes, no), back | help)"))
    assert(typeChecks("menu(help | yes, yes | help, help)"))
    assert(typeChecks("replyKeyboard(row(Text(\"Yes\"), contact))"))
    assert(typeChecks("menu.row(help, yes)"))
    assert(!typeChecks("menu()"))
    assert(!typeChecks("replyKeyboard()"))
    assert(!typeChecks("row()"))
    assert(!typeChecks("menu(alien)"))
    assert(!typeChecks("menu(yes | alien)"))
    assert(!typeChecks("menu(row(yes, alien))"))
    assert(!typeChecks("menu.row(yes, alien)"))
    assert(!typeChecks("menu(yes).row(alien)"))
    assert(!typeChecks("menu(yes).append(Section.one(alien))"))
    assert(!typeChecks("menu(yes) ++ keyboard.of[Other](alien)"))
    assert(!typeChecks("menu(row(back).addWhen(false)(alien))"))
    assert(!typeChecks("menu.grid(List(1), 2)(_ => alien)"))
    assert(!typeChecks("menu(contact)"))
    assert(!typeChecks("replyKeyboard(yes)"))
    assert(!typeChecks("row(yes, contact)"))
    assert(!typeChecks("contact | yes"))
    assert(!typeChecks("yes | contact"))
    assert(!typeChecks("request.withKeyboard(Section.one(yes))"))
    assert(!typeChecks("request.withKeyboard(row(yes))"))
    assert(!typeChecks("""Text("Q").callback("raw")"""))
    assert(!typeChecks("""menu(Text("Q").callback(CallbackData("raw")))"""))
  }

  test("row and | normalize singleton buttons and passive rows through withKeyboard") {
    val passive: Row[Action] = row(help)
    val first: Row[Action] = help | yes | no
    val layout: InlineLayout[Action] = menu(first, back | help, help)
    val expected = menu(row(help, yes, no), row(back, help), passive)
    assertEquals(layout.validate, expected.validate)
    val markup = layout.build.toOption.get
    assertEquals(markup.inlineKeyboard.map(_.size), Vector(3, 2, 1))
    assertEquals(request.withKeyboard(layout).toOption.get.replyMarkup, Some(markup))
    assertEquals(menu(yes | no, back | help).build, keyboard.row(yes, no).row(back, help).build)
  }

  test("typed rendering uses the receiving menu codec while legacy rows keep button codecs") {
    val alternative = CallbackCodec.instance[Action](_ => CallbackData("alt"))(_ => None)
    val alternate = keyboard.of[Action](using alternative)
    val foreign = Text("Yes").callback(Action.Yes)(using alternative)
    val legacy: InlineKey = foreign
    val a = bot.InlineKeyboardButton.Action
    val normal = a.CallbackData(CallbackData("v1:y"))
    val changed = a.CallbackData(CallbackData("alt"))
    val combined = menu(yes) ++ alternate(foreign)
    assertEquals(combined.build.toOption.get.inlineKeyboard.flatten.map(_.action), Vector(normal, normal))
    assertEquals(keyboard.row(legacy, yes, alien).build.toOption.get.inlineKeyboard.head.map(_.action),
      Vector(changed, normal, a.CallbackData(CallbackData("Other:Cancel"))))
    assertEquals(codec.decode(Data(codec.encode(Action.Pick(42)).value)), Some(Action.Pick(42)))
    assertEquals(codec.decode(Data("v2:p:42")), None)
    assertEquals(codec.decode(Data("v1:p:bad")), None)
  }

  test("one-pass grid, optional navigation and mandatory footer preserve row order") {
    val footer = back | help
    val navigation = menu.section(Row.from(List(yes, no).iterator).toList)
    val grid = menu.grid(Iterator(1, 2, 3), 2)(itemButton).toOption.get
    val keys = menu(grid ++ navigation, footer)
    val rows = keys.build.toOption.get.inlineKeyboard.map(_.map(_.text.value))
    assertEquals(rows, Vector(Vector("1", "2"), Vector("3"), Vector("Yes", "No"), Vector("Back", "Help")))
    assertEquals(menu.from(keys.toSection).map(_.build), Some(keys.build))
    assertEquals(menu(footer).prepend(grid).build, menu(grid, footer).build)
    assertEquals(menu(yes).append(grid).toSection.size, 3)
    val empty = menu.grid(List.empty[Int], 2)(itemButton).toOption.get
    assert(menu.from(empty).isEmpty)
    assert(Row.from(List.empty[Key[Action]]).isEmpty)
    assertEquals(menu(empty, footer).build, menu(footer).build)
    assertEquals(menu.grid(List(1), 0)(_ => fail("evaluated")).left.toOption, Some(LayoutError.InvalidWidth(0)))
    assertEquals(menu.grid(List(1), -1)(itemButton).left.toOption, Some(LayoutError.InvalidWidth(-1)))
  }

  test("false conditions are lazy and composition leaves the original row unchanged") {
    val original = Row.one(back)
    val extended = original.addWhen(true)(help)
    val hidden = Section.when[Action](false)(fail("section evaluated"))
    val keys = menu(original.addWhen(false)(fail("key evaluated")))
      .append(hidden).appendWhen(false)(fail("line evaluated"))
    assertEquals(keys.build, menu(back).build)
    assertEquals(menu(extended ++ row(yes)).build, menu(back | help | yes).build)
    assertEquals(original.size, 1)
    assertEquals(Section.one(yes).append(no).size, 2)
  }

  test("validation reports zero-based coordinates, UTF-8 byte length and Unicode code points") {
    val raw = keyboard.of[CallbackData]
    def key(s: String) = Text("Data").callback(CallbackData(s))
    val full = "🌍" * 16
    assert(raw(key(full)).validate.isRight)
    val invalid = raw(help, help | key(full + "!"))
    assertEquals(invalid.validate.left.toOption,
      Some(LayoutError.AtButton(1, 1, LayoutError.CallbackSize(65))))
    assert(request.withKeyboard(invalid).isLeft)
    assertEquals(raw(key("")).validate.left.toOption,
      Some(LayoutError.AtButton(0, 0, LayoutError.CallbackSize(0))))
    assert(menu(Text("Copy").copyText(Text("🌍" * 256))).validate.isRight)
    assertEquals(menu(Text("Copy").copyText(Text("🌍" * 257))).validate.left.toOption,
      Some(LayoutError.AtButton(0, 0, LayoutError.CopyTextLength(257))))
    val styled = yes.withIcon(IconCustomEmojiId("42")).withStyle(bot.KeyboardButton.Style.Primary)
    val button = menu(styled).build.toOption.get.inlineKeyboard.head.head
    assertEquals(button.iconCustomEmojiId, Some(IconCustomEmojiId("42")))
    assertEquals(button.style.map(_.value), Some("primary"))
  }

  test("reply rows normalize labels and preserve mutually exclusive modes through composition") {
    val primary: ReplyRow = row(Text("Yes"), contact)
    val more = replyKeyboard.grid(Iterator("One", "Two", "Three"), 2)(Text(_)).toOption.get
    val layout = replyKeyboard(primary).resized.oneTime.persistent.selective
      .placeholder(InputFieldPlaceholder("🌍" * 64))
      .appendWhen(false)(fail("evaluated")).append(more).append(Text("Cancel"))
    val markup = layout.build.toOption.get
    assertEquals(markup.keyboard.map(_.size), Vector(2, 2, 1, 1))
    assertEquals(markup.keyboard.head, Vector(bot.KeyboardButton(Text("Yes")), contact))
    assert(markup.resizeKeyboard.isDefined && markup.selective.isDefined)
    assert(markup.isPersistent.isDefined && markup.oneTimeKeyboard.isEmpty)
    val once = layout.oneTime.build.toOption.get
    assert(once.isPersistent.isEmpty && once.oneTimeKeyboard.isDefined)
    assertEquals(replyKeyboard(Text("Yes") | contact | Text("Cancel")).build,
      replyKeyboard(primary ++ row(Text("Cancel"))).build)
    assertEquals(replyKeyboard(more, contact).build, replyKeyboard(contact).prepend(more).build)
    assertEquals(replyKeyboard.from(ReplySection.empty), None)
    assertEquals(ReplyRow.from(Iterator.empty), None)
    assertEquals(replyKeyboard.grid(List(1), 0)(_ => contact).left.toOption, Some(LayoutError.InvalidWidth(0)))
    assertEquals(layout.placeholder(InputFieldPlaceholder("🌍" * 65)).validate.left.toOption,
      Some(LayoutError.PlaceholderLength(65)))
    assertEquals(replyKeyboard.remove.build, Right(bot.ReplyKeyboardRemove()))
  }
