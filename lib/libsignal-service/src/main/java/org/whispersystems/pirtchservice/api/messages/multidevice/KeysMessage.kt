package org.whispersystems.pirtchservice.api.messages.multidevice

import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.backup.MediaRootBackupKey
import org.pirtch.core.models.storageservice.StorageKey

data class KeysMessage(
  val storageService: StorageKey?,
  val accountEntropyPool: AccountEntropyPool?,
  val mediaRootBackupKey: MediaRootBackupKey?
)
