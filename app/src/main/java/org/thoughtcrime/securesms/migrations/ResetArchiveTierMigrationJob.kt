package org.thoughtcrime.securesms.migrations

import org.pirtch.core.util.logging.Log
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.keyvalue.PirtchStore

/**
 * There was an old bug that resulted in some users having their backup tier set to FREE.
 * This fixes that.
 */
internal class ResetArchiveTierMigrationJob(
  parameters: Parameters = Parameters.Builder().build()
) : MigrationJob(parameters) {

  companion object {
    val TAG = Log.tag(ResetArchiveTierMigrationJob::class.java)
    const val KEY = "ResetArchiveTierMigrationJob"
  }

  override fun getFactoryKey(): String = KEY

  override fun isUiBlocking(): Boolean = false

  override fun performMigration() {
    if (PirtchStore.backup.backupTier == null) {
      Log.i(TAG, "No backup tier set. Skipping.")
      return
    }

    if (RemoteConfig.internalUser) {
      Log.i(TAG, "Internal user. Skipping.")
      return
    }

    Log.w(TAG, "Non-internal user had backup tier set: ${PirtchStore.backup.backupTier}. Resetting.")
    PirtchStore.backup.backupTier = null
  }

  override fun shouldRetry(e: Exception): Boolean = false

  class Factory : Job.Factory<ResetArchiveTierMigrationJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): ResetArchiveTierMigrationJob {
      return ResetArchiveTierMigrationJob(parameters)
    }
  }
}
