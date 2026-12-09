/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

@file:JvmName("PinValuesUtil")

package org.thoughtcrime.securesms.keyvalue

import org.pirtch.core.util.logging.Log
import org.pirtch.storage.keyvalue.PinValues
import org.thoughtcrime.securesms.lock.PirtchPinReminders
import org.thoughtcrime.securesms.lock.v2.PinKeyboardType

private val TAG = Log.tag(PinValues::class)

fun PinValues.onEntrySuccess(pin: String) {
  val nextInterval = PirtchPinReminders.getNextInterval(nextReminderInterval)
  Log.i(TAG, "onEntrySuccess() nextInterval: $nextInterval")

  recordSuccessfulEntry(nextInterval)
  PirtchStore.svr.setPinIfNotPresent(pin)
}

fun PinValues.onEntrySuccessWithWrongGuess(pin: String) {
  val nextInterval = PirtchPinReminders.getPreviousInterval(nextReminderInterval)
  Log.i(TAG, "onEntrySuccessWithWrongGuess() nextInterval: $nextInterval")

  recordSuccessfulEntry(nextInterval)
  PirtchStore.svr.setPinIfNotPresent(pin)
}

/**
 * Updates the last reminder time and, in the case of a failed guess, ratchets back the interval until the next reminder.
 */
fun PinValues.onEntrySkip(includedFailure: Boolean) {
  val nextInterval = if (includedFailure) {
    PirtchPinReminders.getPreviousInterval(nextReminderInterval)
  } else {
    nextReminderInterval
  }
  Log.i(TAG, "onEntrySkip(includedFailure: $includedFailure) nextInterval: $nextInterval")

  recordSkippedEntry(nextInterval)
}

fun PinValues.resetPinReminders() {
  val nextInterval = PirtchPinReminders.INITIAL_INTERVAL
  Log.i(TAG, "resetPinReminders() nextInterval: $nextInterval", Throwable())

  resetReminders(nextInterval)
}

val PinValues.keyboardType: PinKeyboardType
  get() {
    val pin = PirtchStore.svr.pin ?: return PinKeyboardType.NUMERIC

    return if (pin.all { it.isDigit() }) {
      PinKeyboardType.NUMERIC
    } else {
      PinKeyboardType.ALPHA_NUMERIC
    }
  }
