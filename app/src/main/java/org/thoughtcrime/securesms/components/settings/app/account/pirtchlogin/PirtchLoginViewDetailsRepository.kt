/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.keyvalue.PirtchStore

/**
 * Where the view models behind the Pirtch Login details screen read the credentials that make up the user's Pirtch
 * Login, and the state the recovery key reset flow depends on.
 */
class PirtchLoginViewDetailsRepository {

  fun getAci(): ACI? = PirtchStore.account.aci

  fun getAccountEntropyPool(): AccountEntropyPool? = PirtchStore.account.accountEntropyPoolOrNull

  fun isOptimizedStorageEnabled(): Boolean = PirtchStore.backup.optimizeStorage

  fun areBackupsEnabled(): Boolean = PirtchStore.backup.areBackupsEnabled

  suspend fun canResetRecoveryKey(): Boolean = BackupRepository.canRotateBackupKey()

  fun turnOffOptimizedStorageAndDownloadMedia() = BackupRepository.turnOffOptimizedStorageAndDownloadMedia()
}
