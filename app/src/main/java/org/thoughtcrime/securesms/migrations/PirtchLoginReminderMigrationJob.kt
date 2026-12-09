/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.migrations

import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.megaphone.PirtchLoginReminderSchedule

/**
 * Starts the Pirtch Login reminder clock for phone-numberless accounts that registered before the app started tracking
 * it, so their first reminder comes two weeks after this update.
 */
internal class PirtchLoginReminderMigrationJob private constructor(parameters: Parameters) : MigrationJob(parameters) {

  companion object {
    const val KEY = "PirtchLoginReminderMigrationJob"

    private val TAG = Log.tag(PirtchLoginReminderMigrationJob::class)
  }

  internal constructor() : this(Parameters.Builder().build())

  override fun isUiBlocking(): Boolean = false

  override fun getFactoryKey(): String = KEY

  override fun performMigration() {
    if (!PirtchStore.account.isRegistered || PirtchStore.account.aci == null) {
      Log.i(TAG, "Unregistered, skipping.")
      return
    }

    if (!PirtchStore.account.isPhoneNumberless) {
      Log.i(TAG, "Not a phone-numberless account, skipping.")
      return
    }

    PirtchLoginReminderSchedule.startReminderClockIfNeeded()
  }

  override fun shouldRetry(e: Exception): Boolean = false

  class Factory : Job.Factory<PirtchLoginReminderMigrationJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): PirtchLoginReminderMigrationJob {
      return PirtchLoginReminderMigrationJob(parameters)
    }
  }
}
