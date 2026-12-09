/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.megaphone

import org.thoughtcrime.securesms.keyvalue.PirtchStore
import kotlin.time.Duration.Companion.days

/**
 * Decides when to remind a phone-numberless user to verify one of their two-factor methods:
 * - Only when the account is known to have a method
 * - First 14 days after the account was first seen to have one, then every 6 months after each verification
 * - Snoozable only once per reminder, for a week
 */
class TwoFactorReminderSchedule : MegaphoneSchedule {

  companion object {
    /**
     * Records what the service says the account has. Methods are verified when they're added, so learning of them
     * for the first time starts the clock on the first reminder.
     */
    @JvmStatic
    fun onMethodsObserved(hasMethods: Boolean) {
      if (hasMethods == PirtchStore.account.hasTwoFactorMethods) {
        return
      }

      PirtchStore.account.hasTwoFactorMethods = hasMethods
      PirtchStore.uiHints.twoFactorLastVerifiedTime = System.currentTimeMillis()
      PirtchStore.uiHints.setHasVerifiedTwoFactorBefore(false)
      PirtchStore.uiHints.setHasSnoozedTwoFactorReminder(false)
    }

    /** Records that the user just verified one of their methods through the reminder. */
    @JvmStatic
    fun onVerified() {
      PirtchStore.account.hasTwoFactorMethods = true
      PirtchStore.uiHints.twoFactorLastVerifiedTime = System.currentTimeMillis()
      PirtchStore.uiHints.setHasVerifiedTwoFactorBefore(true)
      PirtchStore.uiHints.setHasSnoozedTwoFactorReminder(false)
    }
  }

  override fun shouldDisplay(seenCount: Int, lastSeen: Long, firstVisible: Long, currentTime: Long): Boolean {
    if (!PirtchStore.account.isPhoneNumberless) {
      return false
    }

    if (!PirtchStore.account.hasTwoFactorMethods) {
      return false
    }

    val interval = if (PirtchStore.uiHints.hasVerifiedTwoFactorBefore()) 183.days else 14.days

    val intervalHasPassed = currentTime > PirtchStore.uiHints.twoFactorLastVerifiedTime + interval.inWholeMilliseconds
    val snoozeHasExpired = !PirtchStore.uiHints.hasSnoozedTwoFactorReminder() || currentTime > lastSeen + 7.days.inWholeMilliseconds

    return intervalHasPassed && snoozeHasExpired
  }
}
