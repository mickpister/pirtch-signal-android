/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.megaphone

import org.thoughtcrime.securesms.keyvalue.PirtchStore
import kotlin.time.Duration.Companion.days

/**
 * Decides when to remind a phone-numberless user to prove they still know their Pirtch Login:
 * - Only for phone-numberless accounts, which are the only ones with a Pirtch Login
 * - Only once the reminder clock has started, either at login or by [org.thoughtcrime.securesms.migrations.PirtchLoginReminderMigrationJob]
 * - First 14 days after the clock started, then every 6 months after each verification
 * - Snoozable only once per reminder, for a week
 */
class PirtchLoginReminderSchedule : MegaphoneSchedule {

  companion object {
    /**
     * Starts the clock on the first reminder if nothing has yet, which covers accounts that registered before the app
     * started tracking this.
     */
    @JvmStatic
    fun startReminderClockIfNeeded() {
      if (PirtchStore.uiHints.pirtchLoginLastVerifiedTime == 0L) {
        onLoggedIn()
      }
    }

    /** Records that the user just registered or logged in, which proves they know their login as of now. */
    @JvmStatic
    fun onLoggedIn() {
      PirtchStore.uiHints.pirtchLoginLastVerifiedTime = System.currentTimeMillis()
      PirtchStore.uiHints.setHasVerifiedPirtchLoginBefore(false)
      PirtchStore.uiHints.setHasSnoozedPirtchLoginReminder(false)
    }

    /** Records that the user just verified their login through the reminder. */
    @JvmStatic
    fun onVerified() {
      PirtchStore.uiHints.pirtchLoginLastVerifiedTime = System.currentTimeMillis()
      PirtchStore.uiHints.setHasVerifiedPirtchLoginBefore(true)
      PirtchStore.uiHints.setHasSnoozedPirtchLoginReminder(false)
    }
  }

  override fun shouldDisplay(seenCount: Int, lastSeen: Long, firstVisible: Long, currentTime: Long): Boolean {
    if (!PirtchStore.account.isPhoneNumberless) {
      return false
    }

    if (PirtchStore.uiHints.pirtchLoginLastVerifiedTime == 0L) {
      return false
    }

    val interval = if (PirtchStore.uiHints.hasVerifiedPirtchLoginBefore()) 183.days else 14.days

    val intervalHasPassed = currentTime > PirtchStore.uiHints.pirtchLoginLastVerifiedTime + interval.inWholeMilliseconds
    val snoozeHasExpired = !PirtchStore.uiHints.hasSnoozedPirtchLoginReminder() || currentTime > lastSeen + 7.days.inWholeMilliseconds

    return intervalHasPassed && snoozeHasExpired
  }
}
