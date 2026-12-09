/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.registration.v2

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import com.google.common.io.CountingInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.pirtch.archive.LocalBackupRestoreProgress
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.MasterKey
import org.pirtch.core.models.ServiceId
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.ServiceId.PNI
import org.pirtch.core.models.backup.MediaRootBackupKey
import org.pirtch.core.models.backup.MessageBackupKey
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.AppUtil
import org.pirtch.core.util.Result
import org.pirtch.core.util.StreamUtil
import org.pirtch.core.util.crypto.AttachmentSecretProvider
import org.pirtch.core.util.eventbus.EventBus
import org.pirtch.core.util.getLength
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.nullIfBlank
import org.pirtch.registration.PreExistingRegistrationData
import org.pirtch.registration.RestoreDecision
import org.pirtch.registration.StorageController
import org.pirtch.registration.StoredProfileData
import org.pirtch.registration.proto.AccountData
import org.pirtch.registration.proto.RegistrationData
import org.pirtch.registration.screens.localbackuprestore.LocalBackupInfo
import org.pirtch.registration.screens.messagesync.LinkAndSyncProgress
import org.pirtch.registration.screens.remotebackuprestore.RemoteBackupRestoreProgress
import org.pirtch.storage.keyvalue.Completed
import org.pirtch.storage.keyvalue.NewAccount
import org.pirtch.storage.keyvalue.PhoneNumberPrivacyValues
import org.pirtch.storage.keyvalue.Skipped
import org.pirtch.storage.keyvalue.isDecisionPending
import org.pirtch.storage.protos.RestoreDecisionState
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.zkgroup.profiles.ProfileKey
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.backup.BackupEvent
import org.thoughtcrime.securesms.backup.FullBackupImporter
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.backup.v2.RemoteRestoreResult
import org.thoughtcrime.securesms.backup.v2.RestoreV2Event
import org.thoughtcrime.securesms.backup.v2.local.ArchiveFileSystem
import org.thoughtcrime.securesms.backup.v2.local.LocalArchiver
import org.thoughtcrime.securesms.backup.v2.local.SnapshotFileSystem
import org.thoughtcrime.securesms.crypto.AppAttachmentSecretStore
import org.thoughtcrime.securesms.crypto.PreKeyUtil
import org.thoughtcrime.securesms.crypto.ProfileKeyUtil
import org.thoughtcrime.securesms.crypto.SenderKeyUtil
import org.thoughtcrime.securesms.crypto.storage.PirtchServiceAccountDataStoreImpl
import org.thoughtcrime.securesms.crypto.storage.PreKeyMetadataStore
import org.thoughtcrime.securesms.database.IdentityTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.impl.DataRestoreConstraint
import org.thoughtcrime.securesms.jobmanager.runJobBlocking
import org.thoughtcrime.securesms.jobs.CheckKeyTransparencyJob
import org.thoughtcrime.securesms.jobs.DirectoryRefreshJob
import org.thoughtcrime.securesms.jobs.LocalBackupRestoreMediaJob
import org.thoughtcrime.securesms.jobs.PreKeysSyncJob
import org.thoughtcrime.securesms.jobs.ReclaimUsernameAndLinkJob
import org.thoughtcrime.securesms.jobs.RefreshOwnProfileJob
import org.thoughtcrime.securesms.jobs.RotateCertificateJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.megaphone.PirtchLoginReminderSchedule
import org.thoughtcrime.securesms.megaphone.TwoFactorReminderSchedule
import org.thoughtcrime.securesms.pin.SvrRepository
import org.thoughtcrime.securesms.profiles.AvatarHelper
import org.thoughtcrime.securesms.profiles.manage.UsernameRepository
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.registration.util.RegistrationUtil
import org.thoughtcrime.securesms.service.BackupProgressService
import org.thoughtcrime.securesms.service.DirectoryRefreshListener
import org.thoughtcrime.securesms.service.LocalBackupListener
import org.thoughtcrime.securesms.service.RotateSignedPreKeyListener
import org.thoughtcrime.securesms.util.BackupUtil
import org.whispersystems.pirtchservice.api.link.TransferArchiveResponse
import org.whispersystems.pirtchservice.api.push.UsernameLinkComponents
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.jvm.optionals.getOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Implementation of [StorageController] that bridges to the app's existing storage infrastructure.
 */
class AppRegistrationStorageController(private val context: Context) : StorageController {

  /**
   * Serializes access to the in-progress registration data blob. Updates are read-modify-write, and concurrent
   * writers (e.g. a flow-state save racing an account-data write) would otherwise lose one of the updates. Reads
   * take the lock too, since a write deletes the previous blob after swapping the URI.
   */
  private val inProgressDataLock = Mutex()

  /**
   * Restarts the process-wide network stack after account data is applied. Overridable only so tests can avoid
   * touching the real, suite-shared network module; production must never replace it.
   */
  @VisibleForTesting
  internal var restartNetwork: () -> Unit = {
    AppDependencies.resetNetwork()
    AppDependencies.startNetwork()
  }

  companion object {
    private val TAG = Log.tag(AppRegistrationStorageController::class)
    private const val TEMP_PROTO_FILENAME = "registration-in-progress.proto"
    private val MODERN_BACKUP_PATTERN = Regex("^pirtch-backup-(\\d{4})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})$")
    private val LEGACY_BACKUP_PATTERN = Regex("^pirtch-(\\d{4})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})-(\\d{2})\\.backup$")
  }

  override suspend fun getPreExistingRegistrationData(): PreExistingRegistrationData? = withContext(Dispatchers.Default) {
    if (!PirtchStore.account.isRegistered) {
      return@withContext null
    }

    val aci = PirtchStore.account.aci ?: return@withContext null
    val pni = PirtchStore.account.pni ?: return@withContext null
    val e164 = PirtchStore.account.e164 ?: return@withContext null
    val servicePassword = PirtchStore.account.servicePassword ?: return@withContext null
    val aep = PirtchStore.account.accountEntropyPool

    val aciIdentityKeyPair = PirtchStore.account.aciIdentityKey
    val pniIdentityKeyPair = PirtchStore.account.pniIdentityKey

    PreExistingRegistrationData(
      e164 = e164,
      aci = aci,
      pni = pni,
      servicePassword = servicePassword,
      aep = aep,
      registrationLockEnabled = PirtchStore.svr.isRegistrationLockEnabled,
      unrestrictedUnidentifiedAccess = PirtchStore.settings.isUniversalUnidentifiedAccess,
      aciIdentityKeyPair = aciIdentityKeyPair,
      pniIdentityKeyPair = pniIdentityKeyPair
    )
  }

  override suspend fun clearAllData() = withContext(Dispatchers.IO) {
    inProgressDataLock.withLock {
      PirtchStore.registration.inProgressRegistrationDataBlobUri?.toUri()?.let { AppDependencies.blobs.delete(context, it) }
      PirtchStore.registration.inProgressRegistrationDataBlobUri = null
    }

    // Best-effort cleanup of the legacy plaintext file written by older builds.
    File(context.cacheDir, TEMP_PROTO_FILENAME).takeIf { it.exists() }?.delete()
    Unit
  }

  override suspend fun clearLocalDataAndRestart() = withContext(Dispatchers.Main) {
    Log.w(TAG, "[clearLocalDataAndRestart] Wiping all local app data and attempting to relaunch.")
    AppUtil.clearAllDataAndRestart(context)
  }

  override suspend fun getStoredProfileData(): StoredProfileData = withContext(Dispatchers.IO) {
    if (!PirtchStore.account.isRegistered) {
      return@withContext StoredProfileData()
    }

    val self = Recipient.self()
    val profileName = self.profileName

    val avatar: ByteArray? = if (AvatarHelper.hasAvatar(context, self.id)) {
      try {
        AvatarHelper.getAvatar(context, self.id)?.use { StreamUtil.readFully(it) }
      } catch (e: IOException) {
        Log.w(TAG, "[getStoredProfileData] Failed to read self avatar.", e)
        null
      }
    } else {
      null
    }

    val discoverable: Boolean? = when (PirtchStore.phoneNumberPrivacy.phoneNumberDiscoverabilityMode) {
      PhoneNumberPrivacyValues.PhoneNumberDiscoverabilityMode.DISCOVERABLE -> true
      PhoneNumberPrivacyValues.PhoneNumberDiscoverabilityMode.NOT_DISCOVERABLE -> false
      PhoneNumberPrivacyValues.PhoneNumberDiscoverabilityMode.UNDECIDED -> null
    }

    StoredProfileData(
      givenName = profileName.givenName,
      familyName = profileName.familyName,
      avatar = avatar,
      discoverableByPhoneNumber = discoverable
    )
  }

  override suspend fun readInProgressRegistrationData(): RegistrationData = withContext(Dispatchers.IO) {
    inProgressDataLock.withLock {
      readInProgressRegistrationDataInternal()
    }
  }

  override suspend fun updateInProgressRegistrationData(updater: RegistrationData.Builder.() -> Unit) = withContext(Dispatchers.IO) {
    inProgressDataLock.withLock {
      val current = readInProgressRegistrationDataInternal()
      val updated = current.newBuilder().apply(updater).build()
      writeRegistrationData(updated)
    }
  }

  private fun readInProgressRegistrationDataInternal(): RegistrationData {
    val uri = PirtchStore.registration.inProgressRegistrationDataBlobUri?.toUri() ?: return RegistrationData()
    return try {
      AppDependencies.blobs.getStream(context, uri).use { RegistrationData.ADAPTER.decode(it) }
    } catch (e: Exception) {
      Log.w(TAG, "Failed to read/decode in-progress registration data, returning empty.", e)
      RegistrationData()
    }
  }

  override suspend fun commitRegistrationData() = withContext(Dispatchers.IO) {
    val data = readInProgressRegistrationData()
    val accountData = data.accountData

    val masterKey: MasterKey? = applyAccountEntropyPool(data)

    // We only want to apply account data a single time
    val svrStateUpdated = if (!data.accountDataCommitted && accountData != null && accountData.isComplete()) {
      applyAccountData(
        accountData = accountData,
        pin = data.pin,
        registrationLockEnabled = data.registrationLockEnabled,
        masterKey = masterKey
      )
      updateInProgressRegistrationData { accountDataCommitted = true }
      true
    } else {
      false
    }

    // Handle PIN/master key
    if (data.pin.isNotEmpty() && masterKey != null && accountData?.linkedDeviceData == null) {
      // We call this same function in applyAccountData, so just avoiding double-calls
      if (!svrStateUpdated) {
        SvrRepository.onRegistrationComplete(
          masterKey = masterKey,
          userPin = data.pin,
          hasPinToRestore = true,
          setRegistrationLockEnabled = data.registrationLockEnabled,
          restoredAEP = data.accountEntropyPool.isNotEmpty()
        )
      }
    } else if (data.pinOptedOut && accountData?.linkedDeviceData == null) {
      Log.i(TAG, "[commitRegistrationData] User opted out of creating a PIN. Applying opt-out.")
      SvrRepository.optOutOfPin(rotateAep = false)
    }

    // This must be set last, as SvrRepository.onRegistrationComplete will have  cleared the initial-restore key after recognizing the AEP-derived master key as our own.
    if (data.masterKeyForInitialDataRestore.size > 0) {
      PirtchStore.svr.masterKeyForInitialDataRestore = MasterKey(data.masterKeyForInitialDataRestore.toByteArray())
    }

    RegistrationUtil.maybeMarkRegistrationComplete()
  }

  override suspend fun onRegistrationFlowFinished() = withContext(Dispatchers.Default) {
    if (PirtchStore.account.isPhoneNumberless) {
      // Getting through registration means the user knows their Pirtch Login right now, so the reminder can wait.
      PirtchLoginReminderSchedule.onLoggedIn()
    }

    if (PirtchStore.misc.needsUsernameRestore) {
      Log.i(TAG, "[onRegistrationFlowFinished] Username reclaim is still pending. Enqueuing a job to handle it.")
      AppDependencies.jobManager.add(ReclaimUsernameAndLinkJob())
    }
  }

  override suspend fun saveUsername(username: String, usernameLink: UsernameLinkComponents) = withContext(Dispatchers.IO) {
    UsernameRepository.persistUsernameAndLink(username, usernameLink)
    PirtchStore.uiHints.markHasSetOrSkippedUsernameCreation()
  }

  override suspend fun markHasTwoFactorMethods() = withContext(Dispatchers.Default) {
    TwoFactorReminderSchedule.onMethodsObserved(true)
  }

  override suspend fun setRestoreDecision(decision: RestoreDecision) = withContext(Dispatchers.Default) {
    if (!PirtchStore.registration.restoreDecisionState.isDecisionPending) {
      return@withContext
    }

    PirtchStore.registration.restoreDecisionState = when (decision) {
      RestoreDecision.NEW_ACCOUNT -> RestoreDecisionState.NewAccount
      RestoreDecision.SKIPPED -> RestoreDecisionState.Skipped
      RestoreDecision.COMPLETED -> RestoreDecisionState.Completed
    }

    if (decision == RestoreDecision.COMPLETED) {
      Log.i(TAG, "[setRestoreDecision] Data was restored. Clearing onboarding state.")
      PirtchStore.onboarding.clearAll()
    }

    RegistrationUtil.maybeMarkRegistrationComplete()
  }

  override fun restoreLocalBackupV1(rootUri: Uri, backupUri: Uri, passphrase: String): Flow<LocalBackupRestoreProgress> = callbackFlow {
    Log.d(TAG, "Starting V1 local backup restore from: $backupUri")

    trySend(LocalBackupRestoreProgress.Preparing)

    // The importer only reports a running frame count with no total, so we track bytes read from the backup file against
    // its size to produce a real progress fraction, sampling the counting stream on each frame-progress event.
    val totalBytes = context.contentResolver.getLength(backupUri) ?: 0L
    var countingStream: CountingInputStream? = null

    val subscription = EventBus.default.subscribe<BackupEvent> { event ->
      if (event.type == BackupEvent.Type.PROGRESS) {
        trySend(LocalBackupRestoreProgress.InProgress(bytesRead = countingStream?.count ?: 0L, totalBytes = totalBytes))
      }
    }

    launch(Dispatchers.IO) {
      val progressService = BackupProgressService.start(context, context.getString(R.string.BackupProgressService_title))
      DataRestoreConstraint.isRestoringData = true
      try {
        if (!FullBackupImporter.validatePassphrase(context, backupUri, passphrase)) {
          Log.w(TAG, "V1 restore failed: incorrect passphrase")
          trySend(LocalBackupRestoreProgress.IncorrectCredential)
          return@launch
        }

        // If this flow has already committed an account locally, keep its fresh key material out of the restore.
        val inProgressData = readInProgressRegistrationData()
        val excludeKeyTables = inProgressData.accountDataCommitted

        val database = PirtchDatabase.backupDatabase
        val inputStream = context.contentResolver.openInputStream(backupUri) ?: throw IOException("Unable to open backup stream for $backupUri")
        CountingInputStream(inputStream).use { counting ->
          countingStream = counting
          FullBackupImporter.importFile(
            context,
            AttachmentSecretProvider.getInstance(context, AppAttachmentSecretStore).getOrCreateAttachmentSecret(),
            database,
            counting,
            passphrase,
            excludeKeyTables
          )
        }

        PirtchDatabase.runPostBackupRestoreTasks(database)

        // The importer writes the restored key-value store straight to disk, bypassing the in-memory PirtchStore cache.
        // Reset it so the state we read below reflects the restored values rather than stale pre-restore ones.
        PirtchStore.onPostBackupRestore()

        val committedAccountData = inProgressData.accountData
        if (inProgressData.accountDataCommitted && committedAccountData != null) {
          Log.i(TAG, "V1 restore ran after an account was committed. Restoring the committed account state the backup overwrote.")
          restoreCommittedAccountAfterV1Restore(inProgressData, committedAccountData)
        }

        reenableLegacyLocalBackups(rootUri, passphrase)

        trySend(readRestoredLocalBackupState(includePreRegistrationKeys = true))
        Log.d(TAG, "V1 restore complete.")
      } catch (e: FullBackupImporter.DatabaseDowngradeException) {
        Log.w(TAG, "V1 restore failed: database downgrade", e)
        trySend(LocalBackupRestoreProgress.Error(e))
      } catch (e: Exception) {
        Log.w(TAG, "V1 restore failed", e)
        trySend(LocalBackupRestoreProgress.Error(e))
      } finally {
        DataRestoreConstraint.isRestoringData = false
        progressService.close()
        channel.close()
      }
    }

    awaitClose {
      subscription.unsubscribe()
    }
  }

  override suspend fun verifyLocalBackupKey(backupUri: Uri, aep: AccountEntropyPool): Boolean = withContext(Dispatchers.IO) {
    val backupDir = DocumentFile.fromTreeUri(context, backupUri)
    if (backupDir == null || !backupDir.canRead()) {
      Log.w(TAG, "[verifyLocalBackupKey] Could not open backup directory.")
      return@withContext false
    }

    LocalArchiver.canDecryptMainArchive(SnapshotFileSystem(context, backupDir), aep.deriveMessageBackupKey())
  }

  override fun restoreLocalBackupV2(rootUri: Uri, backupUri: Uri, aep: AccountEntropyPool): Flow<LocalBackupRestoreProgress> = callbackFlow {
    Log.d(TAG, "Starting V2 local backup restore from backup=$backupUri, root=$rootUri")

    trySend(LocalBackupRestoreProgress.Preparing)

    // The import posts RestoreV2Event frame-progress events as it reads through the main archive stream, tracking bytes
    // read against the stream length. Bridge those into InProgress so the UI can show a real percentage.
    val subscription = EventBus.default.subscribe<RestoreV2Event> { event ->
      if (event.type == RestoreV2Event.Type.PROGRESS_RESTORE) {
        trySend(LocalBackupRestoreProgress.InProgress(bytesRead = event.count.inWholeBytes, totalBytes = event.estimatedTotalCount.inWholeBytes))
      }
    }

    launch(Dispatchers.IO) {
      val progressService = BackupProgressService.start(context, context.getString(R.string.BackupProgressService_title))
      DataRestoreConstraint.isRestoringData = true
      try {
        val backupDir = DocumentFile.fromTreeUri(context, backupUri)
        if (backupDir == null || !backupDir.canRead()) {
          trySend(LocalBackupRestoreProgress.Error(IllegalStateException("Could not open backup directory")))
          return@launch
        }

        val selfAci = PirtchStore.account.aci
        val selfPni = PirtchStore.account.pni
        val selfE164 = PirtchStore.account.e164

        if (selfAci == null) {
          trySend(LocalBackupRestoreProgress.Error(IllegalStateException("Account not registered, cannot restore V2 backup")))
          return@launch
        }

        val selfData = BackupRepository.SelfData(selfAci, selfPni, selfE164, ProfileKeyUtil.getSelfProfileKey())
        val messageBackupKey = aep.deriveMessageBackupKey()
        val snapshotFileSystem = SnapshotFileSystem(context, backupDir)

        if (!LocalArchiver.canDecryptMainArchive(snapshotFileSystem, messageBackupKey)) {
          Log.w(TAG, "V2 restore failed: recovery key cannot decrypt backup")
          trySend(LocalBackupRestoreProgress.IncorrectCredential)
          return@launch
        }

        when (val result = LocalArchiver.import(snapshotFileSystem, selfData, messageBackupKey)) {
          is Result.Success -> {
            AppDependencies.jobManager.add(LocalBackupRestoreMediaJob.create(rootUri))

            // The entered recovery key decrypted the backup the user chose to restore, so it always becomes the
            // account's AEP -- even if the backup was made by a different account.
            val aepChanged = adoptAccountEntropyPool(aep)
            updateInProgressRegistrationData { this.accountEntropyPool = aep.value }

            if (aepChanged) {
              Log.i(TAG, "V2 restore changed the account's AEP. Refreshing state derived from the master key.")
              BackupRepository.refreshMasterKeyDependents()
            }

            // Re-enable new-style local backups pointing at the restored location, so the user keeps getting backups.
            // Skip it if the folder is the PirtchBackups directory itself, since it can't be reused as a destination.
            val archiveFileSystem = ArchiveFileSystem.openForRestore(context, rootUri)
            if (archiveFileSystem != null && !archiveFileSystem.isRootedAtPirtchBackups) {
              PirtchStore.backup.newLocalBackupsDirectory = rootUri.toString()
              PirtchStore.backup.newLocalBackupsEnabled = true
              LocalBackupListener.setNextBackupTimeToIntervalFromNow(context)
              LocalBackupListener.schedule(context)
            } else {
              Log.w(TAG, "V2 local backup directory can't be reused as a destination; not re-enabling local backups.")
            }

            trySend(readRestoredLocalBackupState())
            Log.d(TAG, "V2 restore complete.")
          }
          is Result.Failure -> {
            Log.w(TAG, "V2 restore failed: ${result.failure}")
            trySend(LocalBackupRestoreProgress.Error(IOException("V2 restore failed: ${result.failure}")))
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "V2 restore failed", e)
        trySend(LocalBackupRestoreProgress.Error(e))
      } finally {
        DataRestoreConstraint.isRestoringData = false
        progressService.close()
        channel.close()
      }
    }

    awaitClose {
      subscription.unsubscribe()
    }
  }

  override suspend fun scanLocalBackupFolder(folderUri: Uri): List<LocalBackupInfo> = withContext(Dispatchers.IO) {
    // Persist access immediately, while the picker's transient grant is still alive. Restore jobs read from this
    // folder long after the registration activity (and its grant) are gone.
    try {
      val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      context.contentResolver.takePersistableUriPermission(folderUri, takeFlags)
    } catch (e: SecurityException) {
      Log.w(TAG, "Unable to take persistable permission for backup folder", e)
    }

    val folder = DocumentFile.fromTreeUri(context, folderUri) ?: return@withContext emptyList()
    val children = folder.listFiles()

    // If the selected folder contains a PirtchBackups directory, use that instead
    val pirtchBackupsDir = children.firstOrNull { it.isDirectory && it.name == "PirtchBackups" }
    val effectiveChildren = if (pirtchBackupsDir != null) {
      Log.d(TAG, "Found PirtchBackups directory, using it as the effective folder")
      pirtchBackupsDir.listFiles()
    } else {
      children
    }

    val backups = mutableListOf<LocalBackupInfo>()

    // Check for modern backups: requires a 'files' directory and pirtch-backup-* directories
    val hasFilesDir = effectiveChildren.any { it.isDirectory && it.name == "files" }
    if (hasFilesDir) {
      for (child in effectiveChildren) {
        if (!child.isDirectory) continue
        val name = child.name ?: continue
        val match = MODERN_BACKUP_PATTERN.matchEntire(name) ?: continue
        val (year, month, day, hour, minute, second) = match.destructured
        try {
          // V2 snapshot folders are named in UTC (see ArchiveFileSystem.createSnapshot), so convert to the device zone for display.
          val date = LocalDateTime.of(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
            .atOffset(ZoneOffset.UTC)
            .atZoneSameInstant(ZoneId.systemDefault())
            .toLocalDateTime()
          backups.add(
            LocalBackupInfo(
              type = LocalBackupInfo.BackupType.V2,
              date = date,
              name = name,
              uri = child.uri
            )
          )
        } catch (e: Exception) {
          Log.w(TAG, "Failed to parse date from modern backup name: $name", e)
        }
      }
    }

    // Check for legacy backups: pirtch-yyyy-MM-dd-HH-mm-ss.backup files
    for (child in effectiveChildren) {
      if (!child.isFile) continue
      val name = child.name ?: continue
      val match = LEGACY_BACKUP_PATTERN.matchEntire(name) ?: continue
      val (year, month, day, hour, minute, second) = match.destructured
      try {
        val date = LocalDateTime.of(year.toInt(), month.toInt(), day.toInt(), hour.toInt(), minute.toInt(), second.toInt())
        backups.add(
          LocalBackupInfo(
            type = LocalBackupInfo.BackupType.V1,
            date = date,
            name = name,
            uri = child.uri,
            sizeBytes = child.length()
          )
        )
      } catch (e: Exception) {
        Log.w(TAG, "Failed to parse date from legacy backup name: $name", e)
      }
    }

    backups.sortedByDescending { it.date }
  }

  override fun restoreRemoteBackup(aep: AccountEntropyPool): Flow<RemoteBackupRestoreProgress> = callbackFlow {
    val subscription = EventBus.default.subscribe<RestoreV2Event> { event ->
      val progress = when (event.type) {
        RestoreV2Event.Type.PROGRESS_DOWNLOAD -> RemoteBackupRestoreProgress.Downloading(event.count.inWholeBytes, event.estimatedTotalCount.inWholeBytes)
        RestoreV2Event.Type.PROGRESS_RESTORE -> RemoteBackupRestoreProgress.Restoring(event.count.inWholeBytes, event.estimatedTotalCount.inWholeBytes)
        RestoreV2Event.Type.PROGRESS_FINALIZING -> RemoteBackupRestoreProgress.Finalizing
      }
      trySend(progress)
    }

    launch(Dispatchers.IO) {
      try {
        when (val result = BackupRepository.restoreRemoteBackup()) {
          is RemoteRestoreResult.Success -> {
            // The restore adopted the account's existing SVRB chain, so there's nothing left for BackupMessagesJob to re-init.
            PirtchStore.backup.backupSecretRestoreRequired = false

            send(
              RemoteBackupRestoreProgress.Complete(
                restoredSvrPin = PirtchStore.svr.pin,
                restoredProfileKey = PirtchDatabase.recipients.getRecord(result.selfRecipientId).profileKey?.let { ProfileKey(it) }
              )
            )
          }
          RemoteRestoreResult.NetworkError -> {
            send(RemoteBackupRestoreProgress.NetworkError())
          }
          RemoteRestoreResult.Canceled -> {
            send(RemoteBackupRestoreProgress.Canceled)
          }
          RemoteRestoreResult.Failure -> {
            if (PirtchStore.backup.hasInvalidBackupVersion) {
              send(RemoteBackupRestoreProgress.InvalidBackupVersion)
            } else {
              send(RemoteBackupRestoreProgress.GenericError())
            }
          }
          RemoteRestoreResult.PermanentSvrBFailure -> {
            send(RemoteBackupRestoreProgress.PermanentSvrBFailure)
          }
        }
      } catch (e: Exception) {
        Log.w(TAG, "Remote restore failed", e)
        send(RemoteBackupRestoreProgress.GenericError(e))
      } finally {
        channel.close()
      }
    }

    awaitClose {
      subscription.unsubscribe()
    }
  }

  override fun restoreLinkAndSyncBackup(cdn: Int, key: String): Flow<LinkAndSyncProgress> = callbackFlow {
    val ephemeralBackupKeyBytes = readInProgressRegistrationData().accountData?.linkedDeviceData?.ephemeralBackupKey?.toByteArray()

    if (ephemeralBackupKeyBytes == null) {
      Log.i(TAG, "[restoreLinkAndSyncBackup] No ephemeral backup key present; nothing to restore.")
      trySend(LinkAndSyncProgress.Complete)
      channel.close()
      return@callbackFlow
    }

    val subscription = EventBus.default.subscribe<RestoreV2Event> { event ->
      val progress = when (event.type) {
        RestoreV2Event.Type.PROGRESS_DOWNLOAD -> LinkAndSyncProgress.Downloading(event.count, event.estimatedTotalCount)
        RestoreV2Event.Type.PROGRESS_RESTORE -> LinkAndSyncProgress.Restoring(event.count, event.estimatedTotalCount)
        RestoreV2Event.Type.PROGRESS_FINALIZING -> LinkAndSyncProgress.Finalizing
      }
      trySend(progress)
    }

    launch(Dispatchers.IO) {
      try {
        when (val result = BackupRepository.restoreLinkAndSyncBackup(TransferArchiveResponse(cdn = cdn, key = key), MessageBackupKey(ephemeralBackupKeyBytes))) {
          is RemoteRestoreResult.Success -> send(LinkAndSyncProgress.Complete)
          RemoteRestoreResult.Canceled -> Log.i(TAG, "[restoreLinkAndSyncBackup] Restore canceled.")
          else -> {
            Log.w(TAG, "[restoreLinkAndSyncBackup] Link-and-sync restore did not succeed: $result")
            send(LinkAndSyncProgress.Failed())
          }
        }
      } catch (e: CancellationException) {
        Log.d(TAG, "[restoreLinkAndSyncBackup] Restore cancelled, aborting.")
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "[restoreLinkAndSyncBackup] Link-and-sync restore failed.", e)
        send(LinkAndSyncProgress.Failed(e))
      } finally {
        channel.close()
      }
    }

    awaitClose {
      subscription.unsubscribe()
    }
  }

  private suspend fun writeRegistrationData(data: RegistrationData) = withContext(Dispatchers.IO) {
    val stamped = data.newBuilder().lastUpdatedMillis(System.currentTimeMillis()).build()

    val previousUri = PirtchStore.registration.inProgressRegistrationDataBlobUri?.toUri()
    val newUri = AppDependencies.blobs
      .forData(RegistrationData.ADAPTER.encode(stamped))
      .createForMultipleSessionsOnDisk(context)

    PirtchStore.registration.inProgressRegistrationDataBlobUri = newUri.toString()
    previousUri?.let { AppDependencies.blobs.delete(context, it) }
    Unit
  }

  /**
   * The account's master key is always the one derived from the AEP, which we expect to have by the time we commit.
   * Restore it up-front so any master-key-derived state we touch afterwards resolves against the correct value rather
   * than lazily generating a new AEP. Returns the AEP-derived master key, if an AEP is present.
   */
  private fun applyAccountEntropyPool(data: RegistrationData): MasterKey? {
    val accountEntropyPool = data.accountEntropyPool.takeIf { it.isNotEmpty() }?.let { AccountEntropyPool(it) } ?: return null

    if (data.accountData?.linkedDeviceData != null) {
      PirtchStore.account.setAccountEntropyPoolFromPrimaryDevice(accountEntropyPool)
    } else {
      adoptAccountEntropyPool(accountEntropyPool)
    }

    return accountEntropyPool.deriveMasterKey()
  }

  /**
   * Makes [aep] the account's AEP. Clears any dependent data, like SVRB state. Returns true if it replaced a different
   * AEP the account already had.
   */
  private fun adoptAccountEntropyPool(aep: AccountEntropyPool): Boolean {
    val existing = PirtchStore.account.accountEntropyPoolOrNull
    val replacedExisting = existing != null && existing.value != aep.value && PirtchStore.account.aci != null
    if (replacedExisting) {
      Log.w(TAG, "[adoptAccountEntropyPool] Committing an AEP that differs from the one this account already had. Resetting dependent backup state.")
      PirtchStore.backup.nextBackupSecretData = null
      PirtchStore.backup.backupSecretRestoreRequired = true
      PirtchStore.backup.messageBackupInitialized = false
      PirtchStore.backup.messageCredentials.clearAll()
    }

    PirtchStore.account.restoreAccountEntropyPool(aep)
    return replacedExisting
  }

  /** The E164 and PNI are deliberately not required -- an account may have no phone number. */
  private fun AccountData.isComplete(): Boolean {
    return aci.isNotEmpty() && servicePassword.isNotEmpty()
  }

  /**
   * A V1 restore after the account was committed replaces every database table except the prekey tables, and
   * overwrites the identity keys and AEP in [PirtchStore.account] with the backup's. This puts back only that state.
   */
  private fun restoreCommittedAccountAfterV1Restore(inProgressData: RegistrationData, accountData: AccountData) {
    val accountEntropyPool = inProgressData.accountEntropyPool.takeIf { it.isNotEmpty() }?.let { AccountEntropyPool(it) }
    if (accountEntropyPool != null) {
      if (accountData.linkedDeviceData != null) {
        PirtchStore.account.setAccountEntropyPoolFromPrimaryDevice(accountEntropyPool)
      } else {
        PirtchStore.account.restoreAccountEntropyPool(accountEntropyPool)
      }
    }

    val aci = ACI.parseOrThrow(accountData.aci)
    val pni = PNI.parseOrNull(accountData.pni)
    val e164 = accountData.e164?.nullIfBlank()

    val aciIdentityKeyPair = IdentityKeyPair(accountData.aciIdentityKeyPair.toByteArray())
    PirtchStore.account.restoreAciIdentityKeyFromBackup(aciIdentityKeyPair.publicKey.serialize(), aciIdentityKeyPair.privateKey.serialize())

    val pniIdentityKeyPair = accountData.pniIdentityKeyPair.takeIf { it.size > 0 }?.let { IdentityKeyPair(it.toByteArray()) }
    if (pniIdentityKeyPair != null) {
      PirtchStore.account.restorePniIdentityKeyFromBackup(pniIdentityKeyPair.publicKey.serialize(), pniIdentityKeyPair.privateKey.serialize())
    } else if (pni == null) {
      PirtchStore.account.clearPniIdentityKey()
    }

    AppDependencies.resetProtocolStores()

    val aciProtocolStore = AppDependencies.protocolStore.aci()
    val pniProtocolStore = AppDependencies.protocolStore.pniOrNull()

    aciProtocolStore.sessions().archiveAllSessions()
    pniProtocolStore?.sessions()?.archiveAllSessions()
    SenderKeyUtil.clearAllState()

    val profileKey = getOrCreateProfileKey(aci)
    val recipientTable = PirtchDatabase.recipients
    val selfId = recipientTable.getAndPossiblyMergePnpVerified(aci, pni, e164)

    recipientTable.setProfileSharing(selfId, true)
    recipientTable.markRegisteredOrThrow(selfId, aci)
    recipientTable.linkIdsForSelf(aci, pni, e164)
    recipientTable.setProfileKey(selfId, profileKey)

    AppDependencies.recipientCache.clearSelf()

    val now = System.currentTimeMillis()
    saveOwnIdentityKey(selfId, aci, aciProtocolStore, now)
    if (pni != null && pniProtocolStore != null) {
      saveOwnIdentityKey(selfId, pni, pniProtocolStore, now)
    }

    CheckKeyTransparencyJob.enqueueIfNecessary(addDelay = true)
  }

  /**
   * Applies the one-time [AccountData] to permanent storage, registering the account locally. This must only run once
   * per registration, guarded by [RegistrationData.accountDataCommitted].
   */
  private suspend fun applyAccountData(accountData: AccountData, pin: String, registrationLockEnabled: Boolean, masterKey: MasterKey?) {
    Log.i(TAG, "[applyAccountData] Registering account locally.")

    PirtchStore.account.registrationId = accountData.aciRegistrationId
    PirtchStore.account.pniRegistrationId = accountData.pniRegistrationId

    accountData.linkedDeviceData?.let {
      PirtchStore.account.deviceId = it.deviceId
      PirtchStore.account.deviceName = it.deviceName
    }

    val aciIdentityKeyPair = IdentityKeyPair(accountData.aciIdentityKeyPair.toByteArray())
    PirtchStore.account.restoreAciIdentityKeyFromBackup(aciIdentityKeyPair.publicKey.serialize(), aciIdentityKeyPair.privateKey.serialize())

    val pniIdentityKeyPair = accountData.pniIdentityKeyPair.takeIf { it.size > 0 }?.let { IdentityKeyPair(it.toByteArray()) }
    if (pniIdentityKeyPair != null) {
      PirtchStore.account.restorePniIdentityKeyFromBackup(pniIdentityKeyPair.publicKey.serialize(), pniIdentityKeyPair.privateKey.serialize())
    }

    val aci = ACI.parseOrThrow(accountData.aci)
    val pni = PNI.parseOrNull(accountData.pni)
    val e164 = accountData.e164?.nullIfBlank()
    val isAciChanged = PirtchStore.account.aci != aci

    if (isAciChanged && PirtchStore.registration.isRegistrationComplete) {
      Log.i(TAG, "[applyAccountData] Registering a different account than the one this device completed registration for. Clearing registration-complete so the post-registration steps run again.")
      PirtchStore.registration.clearRegistrationComplete()
    }

    if (pni == null) {
      Log.i(TAG, "[applyAccountData] No PNI in the account data. Registering an account with no phone number. Clearing any E164/PNI state from a previous registration.")
      PirtchStore.account.clearE164AndPni()
    }

    PirtchStore.account.setAci(aci)
    if (pni != null) {
      PirtchStore.account.setPni(pni)
    }

    AppDependencies.resetProtocolStores()

    val aciProtocolStore = AppDependencies.protocolStore.aci()
    val pniProtocolStore = AppDependencies.protocolStore.pniOrNull()

    aciProtocolStore.sessions().archiveAllSessions()
    pniProtocolStore?.sessions()?.archiveAllSessions()
    SenderKeyUtil.clearAllState()

    storeSignedAndLastResortPreKeys(aciProtocolStore, PirtchStore.account.aciPreKeys, SignedPreKeyRecord(accountData.aciSignedPreKey.toByteArray()), KyberPreKeyRecord(accountData.aciLastResortKyberPreKey.toByteArray()))
    if (pniProtocolStore != null) {
      storeSignedAndLastResortPreKeys(pniProtocolStore, PirtchStore.account.pniPreKeys, SignedPreKeyRecord(accountData.pniSignedPreKey.toByteArray()), KyberPreKeyRecord(accountData.pniLastResortKyberPreKey.toByteArray()))
    }

    val profileKey = getOrCreateProfileKey(aci)
    val recipientTable = PirtchDatabase.recipients
    val selfId = recipientTable.getAndPossiblyMergePnpVerified(aci, pni, e164)

    recipientTable.setProfileSharing(selfId, true)
    recipientTable.markRegisteredOrThrow(selfId, aci)
    recipientTable.linkIdsForSelf(aci, pni, e164)
    recipientTable.setProfileKey(selfId, profileKey)
    PirtchStore.account.notSyncedRotatedSelfProfileKey = null

    AppDependencies.recipientCache.clearSelf()

    if (e164 != null) {
      PirtchStore.account.setE164(e164)
    }

    val now = System.currentTimeMillis()
    saveOwnIdentityKey(selfId, aci, aciProtocolStore, now)
    if (pni != null && pniProtocolStore != null) {
      saveOwnIdentityKey(selfId, pni, pniProtocolStore, now)
    }

    accountData.linkedDeviceData?.mediaRootBackupKey?.let {
      PirtchStore.backup.mediaRootBackupKey = MediaRootBackupKey(it.toByteArray())
    }

    if (accountData.reRegistration) {
      // The account may already have SVRB data for this backup key. Until we've adopted that chain (either by restoring a backup, or by reading
      // the remote metadata during the first BackupMessagesJob) we must not start a new chain, or the existing remote backup becomes unrestorable.
      Log.i(TAG, "[applyAccountData] Re-registration. Marking that we need to restore SVRB secrets before backing up.")
      PirtchStore.backup.backupSecretRestoreRequired = true

      // Registering releases any username we previously held, so it has to be re-reserved once storage service tells us what it was.
      Log.i(TAG, "[applyAccountData] Re-registration. Marking that we need to reclaim our username and link.")
      PirtchStore.misc.needsUsernameRestore = true

      Log.i(TAG, "[applyAccountData] Re-registration. Clearing onboarding state.")
      PirtchStore.onboarding.clearAll()
    }

    accountData.authCredentialSalt?.let {
      PirtchStore.account.authCredentialSalt = it.toByteArray()
    }

    PirtchStore.account.setServicePassword(accountData.servicePassword)
    PirtchStore.account.setRegistered(registered = true, isAciChanged = isAciChanged)
    PirtchStore.registration.hasPromptedPushRegistration = true
    PirtchStore.account.isUnauthorizedReceived = false

    SvrRepository.onRegistrationComplete(
      masterKey = if (pin.isNotEmpty()) masterKey else null,
      userPin = pin.takeIf { it.isNotEmpty() },
      hasPinToRestore = pin.isNotEmpty(),
      setRegistrationLockEnabled = registrationLockEnabled,
      restoredAEP = PirtchStore.account.restoredAccountEntropyPool
    )

    restartNetwork()
    PreKeysSyncJob.enqueue()

    recipientTable.clearSelfKeyTransparencyData()
    CheckKeyTransparencyJob.enqueueIfNecessary(addDelay = true)

    val jobManager = AppDependencies.jobManager

    if (accountData.linkedDeviceData == null) {
      jobManager.add(DirectoryRefreshJob(false))
      jobManager.add(RotateCertificateJob())

      DirectoryRefreshListener.schedule(context)
      RotateSignedPreKeyListener.schedule(context)
    } else {
      PirtchStore.account.isMultiDevice = true
      jobManager.runJobBlocking(RefreshOwnProfileJob(), 30.seconds)

      jobManager.add(RotateCertificateJob())
      RotateSignedPreKeyListener.schedule(context)
    }

    accountData.linkedDeviceData?.readReceipts?.let { PirtchStore.settings.isReadReceiptsEnabled = it }
  }

  private fun getOrCreateProfileKey(aci: ACI?): ProfileKey {
    val existing = aci?.let { PirtchDatabase.recipients.getByAci(it).getOrNull() }?.let { ProfileKeyUtil.profileKeyOrNull(PirtchDatabase.recipients.getRecord(it).profileKey) }
    return existing ?: ProfileKeyUtil.createNew().also { Log.i(TAG, "[commitRegistrationData] No profile key found, created a new one") }
  }

  private fun saveOwnIdentityKey(selfId: RecipientId, serviceId: ServiceId, protocolStore: PirtchServiceAccountDataStoreImpl, now: Long) {
    protocolStore.identities().saveIdentityWithoutSideEffects(
      selfId,
      serviceId,
      protocolStore.identityKeyPair.publicKey,
      IdentityTable.VerifiedStatus.VERIFIED,
      true,
      now,
      true
    )
  }

  private fun storeSignedAndLastResortPreKeys(protocolStore: PirtchServiceAccountDataStoreImpl, metadataStore: PreKeyMetadataStore, signedPreKey: SignedPreKeyRecord, lastResortKyberPreKey: KyberPreKeyRecord) {
    PreKeyUtil.storeSignedPreKey(protocolStore, metadataStore, signedPreKey)
    metadataStore.isSignedPreKeyRegistered = true
    metadataStore.activeSignedPreKeyId = signedPreKey.id
    metadataStore.lastSignedPreKeyRotationTime = System.currentTimeMillis()

    PreKeyUtil.storeLastResortKyberPreKey(protocolStore, metadataStore, lastResortKyberPreKey)
    metadataStore.lastResortKyberPreKeyId = lastResortKyberPreKey.id
    metadataStore.lastResortKyberPreKeyRotationTime = System.currentTimeMillis()
  }

  /**
   * Persists the restored backup folder as the backup directory and re-enables scheduled local backups, so the user
   * keeps getting backups after restoring. Best-effort: a failure here must not fail the restore itself.
   */
  private fun reenableLegacyLocalBackups(rootUri: Uri, passphrase: String) {
    try {
      PirtchStore.backup.v1BackupPassphrase = passphrase

      val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
      context.contentResolver.takePersistableUriPermission(rootUri, takeFlags)
      PirtchStore.settings.pirtchBackupDirectory = rootUri

      if (BackupUtil.canUserAccessBackupDirectory(context)) {
        LocalBackupListener.setNextBackupTimeToIntervalFromNow(context)
        PirtchStore.settings.isBackupEnabled = true
        LocalBackupListener.schedule(context)
      } else {
        Log.w(TAG, "Can't access restored backup directory; not re-enabling local backups.")
      }
    } catch (e: Exception) {
      Log.w(TAG, "Failed to re-enable local backups after V1 restore.", e)
    }
  }

  private fun readRestoredLocalBackupState(includePreRegistrationKeys: Boolean = false): LocalBackupRestoreProgress.Complete {
    val restoredPin = PirtchStore.svr.pin?.takeIf { it.isNotBlank() }
    val restoredProfileKey = PirtchStore.account.aci
      ?.let { PirtchDatabase.recipients.getByAci(it).getOrNull() }
      ?.let { PirtchDatabase.recipients.getRecord(it).profileKey }
      ?.let { ProfileKey(it) }

    val restoredAccountEntropyPool = if (includePreRegistrationKeys) PirtchStore.account.accountEntropyPoolOrNull else null
    val restoredAciIdentityKey = if (includePreRegistrationKeys && PirtchStore.account.hasAciIdentityKey()) PirtchStore.account.aciIdentityKey else null
    val restoredPniIdentityKey = if (includePreRegistrationKeys && PirtchStore.account.hasPniIdentityKey()) PirtchStore.account.pniIdentityKey else null

    return LocalBackupRestoreProgress.Complete(
      restoredSvrPin = restoredPin,
      restoredProfileKey = restoredProfileKey,
      restoredAccountEntropyPool = restoredAccountEntropyPool,
      restoredAciIdentityKey = restoredAciIdentityKey,
      restoredPniIdentityKey = restoredPniIdentityKey
    )
  }
}
