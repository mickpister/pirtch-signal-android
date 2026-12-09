/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2

import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.backup.MediaRootBackupKey
import org.pirtch.core.models.backup.MessageBackupKey
import org.pirtch.core.util.logging.Log
import org.pirtch.network.service.ArchiveCacheStore
import org.pirtch.storage.keyvalue.isDecisionPending
import org.thoughtcrime.securesms.keyvalue.BackupValues
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.whispersystems.pirtchservice.api.archive.ArchiveServiceCredential
import org.whispersystems.pirtchservice.api.archive.GetArchiveCdnCredentialsResponse
import kotlin.time.Duration

/**
 * Backs [ArchiveCacheStore] with [PirtchStore], which is where all of this state lived before [org.pirtch.network.service.ArchiveService] existed.
 */
object PirtchStoreArchiveCacheStore : ArchiveCacheStore {

  private val TAG = Log.tag(PirtchStoreArchiveCacheStore::class)

  override val aci: ACI
    get() = PirtchStore.account.requireAci()

  override val messageBackupKey: MessageBackupKey
    get() = PirtchStore.backup.messageBackupKey

  override val mediaRootBackupKey: MediaRootBackupKey
    get() = PirtchStore.backup.mediaRootBackupKey

  override val messageCredentials: ArchiveCacheStore.CredentialCache
    get() = CredentialCache(PirtchStore.backup.messageCredentials)

  override val mediaCredentials: ArchiveCacheStore.CredentialCache
    get() = CredentialCache(PirtchStore.backup.mediaCredentials)

  override var messageBackupInitialized: Boolean
    get() = PirtchStore.backup.messageBackupInitialized
    set(value) {
      PirtchStore.backup.messageBackupInitialized = value
    }

  override var mediaBackupInitialized: Boolean
    get() = PirtchStore.backup.mediaBackupInitialized
    set(value) {
      PirtchStore.backup.mediaBackupInitialized = value
    }

  override var cachedMediaCdnPath: String?
    get() = PirtchStore.backup.cachedMediaCdnPath
    set(value) {
      PirtchStore.backup.cachedMediaCdnPath = value
    }

  override val isLinkedDevice: Boolean
    get() = PirtchStore.account.isLinkedDevice

  override val isPreRestoreDuringRegistration: Boolean
    get() = !PirtchStore.registration.isRegistrationComplete && PirtchStore.registration.restoreDecisionState.isDecisionPending

  override fun onNotEntitled() {
    if (PirtchStore.backup.backupTierInternalOverride != null) {
      Log.w(TAG, "Received status 403, but the internal override is set, so not doing anything.")
      return
    }

    Log.w(TAG, "Received status 403. The user is not in the media tier. Updating local state.")

    if (PirtchStore.backup.backupTier == MessageBackupTier.PAID) {
      Log.w(TAG, "Local device thought it was on PAID tier. Downgrading to FREE tier.")
      PirtchStore.backup.backupTier = MessageBackupTier.FREE
      PirtchStore.backup.backupExpiredAndDowngraded = true
      BackupRepository.scheduleSyncForAccountChange()
    }

    PirtchStore.uiHints.markHasEverEnabledRemoteBackups()
  }

  private class CredentialCache(private val store: BackupValues.CredentialStore) : ArchiveCacheStore.CredentialCache {
    override fun getForTime(currentTime: Duration): ArchiveServiceCredential? = store.byDay.getForCurrentTime(currentTime)

    override fun add(credentials: List<ArchiveServiceCredential>) = store.add(credentials)

    override fun clearOlderThan(currentTime: Duration) = store.clearOlderThan(currentTime)

    override fun clearAll() = store.clearAll()

    override var cdnReadCredentials: GetArchiveCdnCredentialsResponse?
      get() = store.cdnReadCredentials
      set(value) {
        store.cdnReadCredentials = value
      }
  }
}
