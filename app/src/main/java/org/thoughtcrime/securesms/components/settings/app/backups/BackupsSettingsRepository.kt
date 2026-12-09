/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.backups

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.backup.DeletionState
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.util.Environment

/**
 * All of the storage and network access behind [BackupsSettingsViewModel].
 */
object BackupsSettingsRepository {

  /** The user's backup state, kept current for as long as [scope] lives. */
  fun observeBackupState(scope: CoroutineScope): StateFlow<BackupState> {
    return BackupStateObserver(scope, useDatabaseFallbackOnNetworkError = true).backupState
  }

  fun lastBackupTime(): Long = PirtchStore.backup.lastBackupTime

  fun lastBackupTimeFlow(): Flow<Long> = PirtchStore.backup.lastBackupTimeFlow

  fun isPrimaryDevice(): Boolean = PirtchStore.account.isPrimaryDevice

  fun isLinkedDevice(): Boolean = PirtchStore.account.isLinkedDevice

  /** The staging-only override is offered on a primary device in a staging build. */
  fun canOverrideBackupTier(): Boolean = Environment.IS_STAGING && PirtchStore.account.isPrimaryDevice

  fun backupTierInternalOverride(): MessageBackupTier? = PirtchStore.backup.backupTierInternalOverride

  /** Linked devices learn about backups from the primary, so ask for the latest backup file time. */
  suspend fun refreshBackupFileTimestamp() {
    withContext(PirtchDispatchers.IO) {
      BackupRepository.refreshBackupFileTimestamp()
    }
  }

  /** Forces the backup tier to [tier] (or clears the override), then syncs and refreshes the state everyone observes. */
  suspend fun setBackupTierInternalOverride(tier: MessageBackupTier?, scope: CoroutineScope) {
    PirtchStore.backup.backupTierInternalOverride = tier
    PirtchStore.backup.deletionState = DeletionState.NONE
    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
    }
    BackupStateObserver.notifyBackupStateChanged(scope = scope)
  }
}
