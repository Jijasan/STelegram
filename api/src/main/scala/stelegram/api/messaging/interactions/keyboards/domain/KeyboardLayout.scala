package stelegram.api.messaging.interactions.keyboards.domain

import stelegram.bot
import stelegram.api.messaging.interactions.keyboards.domain.validation.LayoutError

sealed trait KeyboardLayout:
  type Markup <: bot.InlineKeyboardMarkup | bot.ReplyKeyboardMarkup | bot.ReplyKeyboardRemove

  def validate: Either[LayoutError, Markup]

  final def build: Either[IllegalArgumentException, Markup] =
    validate.left.map(_.toException)

abstract class InlineKeyboardLayout private[domain] () extends KeyboardLayout:
  final type Markup = bot.InlineKeyboardMarkup

abstract class ReplyKeyboardLayout private[domain] () extends KeyboardLayout:
  final type Markup = bot.ReplyKeyboardMarkup

object KeyboardRemoval extends KeyboardLayout:
  type Markup = bot.ReplyKeyboardRemove

  def validate: Either[LayoutError, Markup] = Right(bot.ReplyKeyboardRemove())
