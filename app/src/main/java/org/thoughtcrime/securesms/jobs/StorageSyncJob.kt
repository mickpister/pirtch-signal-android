package org.thoughtcrime.securesms.jobs

import android.content.Context
import org.pirtch.core.database.SqlUtil
import org.pirtch.core.database.withinTransaction
import org.pirtch.core.models.storageservice.StorageKey
import org.pirtch.core.util.AppForegroundObserver
import org.pirtch.core.util.Base64
import org.pirtch.core.util.Stopwatch
import org.pirtch.core.util.logging.Log
import org.signal.libsignal.protocol.InvalidKeyException
import org.pirtch.network.service.StorageServiceService
import org.pirtch.network.service.StorageServiceService.ManifestIfDifferentVersionResult
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.database.ChatFolderTables.ChatFolderTable
import org.thoughtcrime.securesms.database.IssueReporter
import org.thoughtcrime.securesms.database.NotificationProfileTables
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.StickerTables
import org.thoughtcrime.securesms.database.model.IssuePriority
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.jobs.protos.StorageSyncJobData
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.keyvalue.manifest
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.AccountRecordProcessor
import org.thoughtcrime.securesms.storage.CallLinkRecordProcessor
import org.thoughtcrime.securesms.storage.ChatFolderRecordProcessor
import org.thoughtcrime.securesms.storage.ContactRecordProcessor
import org.thoughtcrime.securesms.storage.FavoriteStickerRecordProcessor
import org.thoughtcrime.securesms.storage.GroupV2RecordProcessor
import org.thoughtcrime.securesms.storage.HiddenStickerPackRecordProcessor
import org.thoughtcrime.securesms.storage.InstalledStickerPackRecordProcessor
import org.thoughtcrime.securesms.storage.NotificationProfileRecordProcessor
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.storage.StorageSyncHelper.WriteOperationResult
import org.thoughtcrime.securesms.storage.StorageSyncLoopDetector
import org.thoughtcrime.securesms.storage.StorageSyncModels
import org.thoughtcrime.securesms.storage.StorageSyncValidations
import org.thoughtcrime.securesms.storage.StoryDistributionListRecordProcessor
import org.thoughtcrime.securesms.transport.RetryLaterException
import org.whispersystems.pirtchservice.api.crypto.UntrustedIdentityException
import org.whispersystems.pirtchservice.api.storage.PirtchAccountRecord
import org.whispersystems.pirtchservice.api.storage.PirtchCallLinkRecord
import org.whispersystems.pirtchservice.api.storage.PirtchChatFolderRecord
import org.whispersystems.pirtchservice.api.storage.PirtchContactRecord
import org.whispersystems.pirtchservice.api.storage.PirtchFavoriteStickerRecord
import org.whispersystems.pirtchservice.api.storage.PirtchGroupV2Record
import org.whispersystems.pirtchservice.api.storage.PirtchHiddenStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.PirtchInstalledStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.PirtchNotificationProfileRecord
import org.whispersystems.pirtchservice.api.storage.PirtchStorageManifest
import org.whispersystems.pirtchservice.api.storage.PirtchStorageRecord
import org.whispersystems.pirtchservice.api.storage.PirtchStoryDistributionListRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.storage.toPirtchAccountRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchCallLinkRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchChatFolderRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchContactRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchFavoriteStickerRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchGroupV2Record
import org.whispersystems.pirtchservice.api.storage.toPirtchHiddenStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchInstalledStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchNotificationProfileRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchStoryDistributionListRecord
import org.whispersystems.pirtchservice.internal.push.SyncMessage
import org.whispersystems.pirtchservice.internal.storage.protos.ManifestRecord
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.stream.Collectors
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/**
 * Does a full sync of our local storage state with the remote storage state. Will write any pending
 * local changes and resolve any conflicts with remote storage.
 *
 * This should be performed whenever a change is made locally, or whenever we want to retrieve
 * changes that have been made remotely.
 *
 * == Important Implementation Notes ==
 *
 * - We want to use a transaction to guarantee atomicity of our changes and to prevent other threads
 * from writing while the sync is happening. But that means we also need to be very careful with
 * what happens inside the transaction. Namely, we *cannot* perform network activity inside the
 * transaction.
 *
 * - This puts us in a funny situation where we have to get remote data, begin a transaction to
 * resolve the sync, and then end the transaction (and therefore commit our changes) *before*
 * we write the data remotely. Normally, this would be dangerous, as our view of the data could
 * fall out of sync if the network request fails. However, because of how the sync works, as long
 * as we don't update our local manifest version until after the network request succeeds, it
 * should all sort itself out in the retry. Because if our network request failed, then we
 * wouldn't have written all of the new IDs, and we'll still see a bunch of remote-only IDs that
 * we'll merge with local data to generate another equally-valid set of remote changes.
 *
 *
 * == Technical Overview ==
 *
 * The Storage Service is, at it's core, a dumb key-value store. It stores various types of records,
 * each of which is given an ID. It also stores a manifest, which has the complete list of all IDs.
 * The manifest has a monotonically-increasing version associated with it. Whenever a change is
 * made to the stored data, you upload a new manifest with the updated ID set.
 *
 * An ID corresponds to an unchanging snapshot of a record. That is, if the underlying record is
 * updated, that update is performed by deleting the old ID/record and inserting a new one. This
 * makes it easy to determine what's changed in a given version of a manifest -- simply diff the
 * list of IDs in the manifest with the list of IDs we have locally.
 *
 * So, at it's core, syncing isn't all that complicated.
 * - If we see the remote manifest version is newer than ours, then we grab the manifest and compute
 * the diff in IDs.
 * - Then, we fetch the actual records that correspond to the remote-only IDs.
 * - Afterwards, we take those records and merge them into our local data store.
 * - Next, we assume that our local state represents the most up-to-date information, and so we
 * calculate and write a change set that represents the diff between our state and the remote
 * state.
 * - Finally, handle any possible records in our "unknown ID store" that might have become known to us.
 *
 * Of course, you'll notice that there's a lot of code to support that goal. That's mostly because
 * converting local data into a format that can be compared with, merged, and eventually written
 * back to both local and remote data stores is tiresome. There's also lots of general bookkeeping,
 * error handling, cleanup scenarios, logging, etc.
 *
 * == Syncing a new field on an existing record ==
 *
 * - Add the field the the respective proto
 * - Update [StorageSyncModels]
 * - Update the respective record processor (i.e [ContactRecordProcessor]). You need to make sure that you're:
 *   - Merging the attributes, likely preferring remote
 *   - Adding to doParamsMatch()
 *   - Adding the parameter to the builder chain when creating a merged model
 *   - Update builder usage in StorageSyncModels
 * - Handle the new data when writing to the local storage
 * (i.e. [RecipientTable.applyStorageSyncContactUpdate]).
 * - Make sure that whenever you change the field in the UI, we rotate the storageId for that row
 * and call [StorageSyncHelper.scheduleSyncForDataChange].
 * - If you're syncing a field that was otherwise already present in the UI, you'll probably want
 * to enqueue a [StorageServiceMigrationJob] as an app migration to make sure it gets
 * synced.
 */
class StorageSyncJob private constructor(parameters: Parameters, private var localManifestOutOfDate: Boolean) : BaseJob(parameters) {

  companion object {
    private val TAG = Log.tag(StorageSyncJob::class.java)

    const val KEY: String = "StorageSyncJobV2"
    const val QUEUE_KEY: String = "StorageSyncingJobs"

    @JvmStatic
    fun forLocalChange(): StorageSyncJob {
      return StorageSyncJob(localManifestOutOfDate = false)
    }

    @JvmStatic
    fun forRemoteChange(): StorageSyncJob {
      return StorageSyncJob(localManifestOutOfDate = true)
    }

    fun forAccountRestore(): StorageSyncJob {
      return StorageSyncJob(localManifestOutOfDate = true, priority = Parameters.PRIORITY_HIGH)
    }
  }

  private constructor(localManifestOutOfDate: Boolean, @Parameters.Priority priority: Int = Parameters.PRIORITY_DEFAULT) : this(
    Parameters.Builder()
      .addConstraint(NetworkConstraint.KEY)
      .setGlobalPriority(priority)
      .setQueue(QUEUE_KEY)
      .setMaxInstancesForFactory(2)
      .setLifespan(TimeUnit.DAYS.toMillis(1))
      .setMaxAttempts(3)
      .build(),
    localManifestOutOfDate
  )

  override fun serialize(): ByteArray {
    return StorageSyncJobData(localManifestOutOfDate = localManifestOutOfDate).encode()
  }

  override fun getFactoryKey(): String = KEY

  @Throws(IOException::class, RetryLaterException::class, UntrustedIdentityException::class)
  override fun onRun() {
    if (!(PirtchStore.svr.hasPin() || PirtchStore.account.restoredAccountEntropyPool || PirtchStore.account.restoredAccountEntropyPoolFromPrimary) && !PirtchStore.svr.hasOptedOut()) {
      Log.i(TAG, "Doesn't have access to storage service. Skipping.")
      return
    }

    if (!PirtchStore.account.isRegistered) {
      Log.i(TAG, "Not registered. Skipping.")
      return
    }

    if (PirtchStore.account.isUnauthorizedReceived) {
      Log.i(TAG, "No longer authorized. Ignoring.")
      return
    }

    if (!Recipient.self().hasAci) {
      Log.w(TAG, "Missing ACI!")
      return
    }

    if (PirtchStore.internal.storageServiceDisabled) {
      Log.w(TAG, "Storage service has been manually disabled. Skipping.")
      return
    }

    if (PirtchStore.account.isLinkedDevice && !PirtchStore.account.restoredAccountEntropyPoolFromPrimary) {
      Log.w(TAG, "Have not restored AEP from primary, skipping.")
      return
    }

    if (!AppForegroundObserver.isForegrounded() && parameters.globalPriority < Parameters.PRIORITY_HIGH) {
      val timeSinceLastBackgroundSync = System.currentTimeMillis() - PirtchStore.storageService.lastBackgroundSyncTime

      if (timeSinceLastBackgroundSync > 0 && timeSinceLastBackgroundSync < RemoteConfig.storageServiceBackgroundSyncInterval.inWholeMilliseconds) {
        Log.w(TAG, "We had a background sync ${timeSinceLastBackgroundSync.milliseconds} ago. Skipping, but marking that we need a sync next time we foreground.")
        PirtchStore.storageService.needsSyncOnForeground = true
        return
      }

      PirtchStore.storageService.lastBackgroundSyncTime = System.currentTimeMillis()
    }

    PirtchStore.storageService.needsSyncOnForeground = false

    val (storageServiceKey, usingTempKey) = PirtchStore.storageService.storageKeyForInitialDataRestore?.let {
      Log.i(TAG, "Using temporary storage key.")
      it to true
    } ?: run {
      PirtchStore.storageService.storageKey to false
    }

    try {
      val needsMultiDeviceSync = performSync(storageServiceKey)

      if (usingTempKey) {
        Log.i(TAG, "Used a temp key. Scheduling a job to rotate the manifest.")
        AppDependencies.jobManager.add(StorageRotateManifestJob())
      }

      if (PirtchStore.account.isMultiDevice && needsMultiDeviceSync) {
        AppDependencies.jobManager.add(MultiDeviceStorageSyncRequestJob())
      }

      PirtchStore.storageService.lastSyncTime = System.currentTimeMillis()
    } catch (e: InvalidKeyException) {
      if (PirtchStore.account.isPrimaryDevice) {
        Log.w(TAG, "Failed to decrypt remote storage! Force-pushing and syncing the storage key to linked devices.", e)

        AppDependencies.jobManager
          .startChain(MultiDeviceKeysUpdateJob())
          .then(StorageForcePushJob())
          .then(MultiDeviceStorageSyncRequestJob())
          .enqueue()
      } else {
        Log.w(TAG, "Failed to decrypt remote storage! Requesting new keys from primary.", e)
        AppDependencies.jobManager.add(MultiDeviceSyncRequestJob(SyncMessage.Request.Type.KEYS))
      }
    }
  }

  override fun onShouldRetry(e: Exception): Boolean {
    return e is IOException || e is RetryLaterException
  }

  override fun onFailure() {
  }

  @Throws(IOException::class, RetryLaterException::class, InvalidKeyException::class)
  private fun performSync(storageServiceKey: StorageKey): Boolean {
    val stopwatch = Stopwatch("StorageSync")
    val db = PirtchDatabase.writableDatabase
    val repository = PirtchNetwork.storageService

    val localManifest = PirtchStore.storageService.manifest
    val fetchRemoteManifest = localManifestOutOfDate || localManifest.version < 1 || runAttempt >= 3
    val remoteManifest = if (fetchRemoteManifest) {
      Log.i(TAG, "Local manifest is invalid. Fetching remote manifest. (localManifestOutOfDate: $localManifestOutOfDate, localManifest.version: ${localManifest.version}, runAttempt: $runAttempt)")
      when (val result = repository.getStorageManifestIfDifferentVersion(storageServiceKey, localManifest.version)) {
        is ManifestIfDifferentVersionResult.DifferentVersion -> result.manifest
        ManifestIfDifferentVersionResult.SameVersion -> localManifest
        is ManifestIfDifferentVersionResult.DecryptionError -> throw result.exception
        is ManifestIfDifferentVersionResult.NetworkError -> throw result.exception
        is ManifestIfDifferentVersionResult.StatusCodeError -> throw result.exception
      }
    } else {
      Log.i(TAG, "Local manifest is potentially valid. Using it in place of fetching the remote manifest.")
      localManifest
    }
    stopwatch.split("remote-manifest")

    var self = freshSelf()
    var needsMultiDeviceSync = false
    var needsForcePush = false
    val identityConflictsPendingRepair = mutableSetOf<StorageId>()

    if (self.storageId == null) {
      Log.w(TAG, "No storageId for self. Generating.")
      PirtchDatabase.recipients.updateStorageId(self.id, StorageSyncHelper.generateKey())
      self = freshSelf()
    }

    Log.i(TAG, "Our version: ${localManifest.versionString}, their version: ${remoteManifest.versionString}")

    if (remoteManifest.version > localManifest.version) {
      Log.i(TAG, "[Remote Sync] Newer manifest version found!")

      var localStorageIdsBeforeMerge = getAllLocalStorageIds(self)
      var idDifference = StorageSyncHelper.findIdDifference(remoteManifest.storageIds, localStorageIdsBeforeMerge)

      if (idDifference.hasTypeMismatches && PirtchStore.account.isPrimaryDevice) {
        Log.w(TAG, "[Remote Sync] Found type mismatches in the ID sets! Scheduling a force push after this sync completes.")
        needsForcePush = true
      }

      Log.i(TAG, "[Remote Sync] Pre-Merge ID Difference :: $idDifference")

      if (idDifference.localOnlyIds.isNotEmpty()) {
        val updatedRecipients = PirtchDatabase.recipients.removeStorageIdsFromLocalOnlyUnregisteredRecipients(idDifference.localOnlyIds)
        val updatedFolders = PirtchDatabase.chatFolders.removeStorageIdsFromLocalOnlyDeletedFolders(idDifference.localOnlyIds)
        val updatedProfiles = PirtchDatabase.notificationProfiles.removeStorageIdsFromLocalOnlyDeletedProfiles(idDifference.localOnlyIds)
        val updatedInstalledPacks = PirtchDatabase.stickers.removeStorageIdsFromLocalOnlyDeletedPacks(idDifference.localOnlyIds)
        val updatedHiddenPacks = PirtchDatabase.stickers.removeStorageIdsFromLocalOnlyUnhiddenPacks(idDifference.localOnlyIds)
        val updatedFavoriteStickers = PirtchDatabase.stickers.removeStorageIdsFromLocalOnlyUnfavoritedStickers(idDifference.localOnlyIds)
        val updatedLists = PirtchDatabase.distributionLists.removeStorageIdsFromLocalOnlyDeletedLists(idDifference.localOnlyIds)
        val updatedCallLinks = PirtchDatabase.callLinks.removeStorageIdsFromLocalOnlyDeletedCallLinks(idDifference.localOnlyIds)

        if (updatedRecipients > 0 || updatedFolders > 0 || updatedProfiles > 0 || updatedInstalledPacks > 0 || updatedHiddenPacks > 0 || updatedFavoriteStickers > 0 || updatedLists > 0 || updatedCallLinks > 0) {
          Log.w(TAG, "Found $updatedRecipients recipients, $updatedFolders folders, $updatedProfiles notification profiles, $updatedInstalledPacks sticker packs, $updatedHiddenPacks hidden sticker packs, $updatedFavoriteStickers favorite stickers, $updatedLists distribution lists, $updatedCallLinks call links that were deleted remotely but only marked unregistered/deleted locally. Removed those from local store. Recalculating diff.")

          localStorageIdsBeforeMerge = getAllLocalStorageIds(self)
          idDifference = StorageSyncHelper.findIdDifference(remoteManifest.storageIds, localStorageIdsBeforeMerge)
        }
      }

      stopwatch.split("remote-id-diff")

      if (!idDifference.isEmpty) {
        Log.i(TAG, "[Remote Sync] Retrieving records for key difference.")

        val remoteOnlyRecords = when (val result = repository.readStorageRecords(storageServiceKey, remoteManifest.recordIkm, idDifference.remoteOnlyIds)) {
          is StorageServiceService.StorageRecordResult.Success -> result.records
          is StorageServiceService.StorageRecordResult.DecryptionError -> throw result.exception
          is StorageServiceService.StorageRecordResult.NetworkError -> throw result.exception
          is StorageServiceService.StorageRecordResult.StatusCodeError -> throw result.exception
        }

        stopwatch.split("remote-records")

        if (remoteOnlyRecords.size != idDifference.remoteOnlyIds.size) {
          Log.w(TAG, "[Remote Sync] Could not find all remote-only records! Requested: ${idDifference.remoteOnlyIds.size}, Found: ${remoteOnlyRecords.size}. These stragglers should naturally get deleted during the sync.")
        }

        val remoteOnly = StorageRecordCollection(remoteOnlyRecords)

        db.beginTransaction()
        try {
          Log.i(TAG, "[Remote Sync] Remote-Only :: Contacts: ${remoteOnly.contacts.size}, GV2: ${remoteOnly.gv2.size}, Account: ${remoteOnly.account.size}, DLists: ${remoteOnly.storyDistributionLists.size}, call links: ${remoteOnly.callLinkRecords.size}, chat folders: ${remoteOnly.chatFolderRecords.size}, notification profiles: ${remoteOnly.notificationProfileRecords.size}, sticker packs: ${remoteOnly.installedStickerPackRecords.size}, hidden sticker packs: ${remoteOnly.hiddenStickerPackRecords.size}, favorite stickers: ${remoteOnly.favoriteStickerRecords.size}")

          processKnownRecords(context, remoteOnly, identityConflictsPendingRepair)

          val unknownInserts: List<PirtchStorageRecord> = remoteOnly.unknown
          val unknownDeletes = idDifference.localOnlyIds.stream().filter { obj: StorageId -> obj.isUnknown }.collect(Collectors.toList())

          Log.i(TAG, "[Remote Sync] Unknowns :: " + unknownInserts.size + " inserts, " + unknownDeletes.size + " deletes")

          PirtchDatabase.unknownStorageIds.insert(unknownInserts)
          PirtchDatabase.unknownStorageIds.delete(unknownDeletes)

          db.setTransactionSuccessful()
        } finally {
          db.endTransaction()
          AppDependencies.databaseObserver.notifyConversationListListeners()
          stopwatch.split("remote-merge-transaction")
        }
      } else {
        Log.i(TAG, "[Remote Sync] Remote version was newer, but there were no remote-only IDs.")
      }
    } else if (remoteManifest.version < localManifest.version) {
      Log.w(TAG, "[Remote Sync] Remote version was older. User might have switched accounts.")
    }

    if (remoteManifest !== localManifest) {
      Log.i(TAG, "[Remote Sync] Saved new manifest. Now at version: ${remoteManifest.versionString}")
      PirtchStore.storageService.manifest = remoteManifest
    }

    Log.i(TAG, "We are up-to-date with the remote storage state.")

    if (remoteManifest.recordIkm == null) {
      Log.w(TAG, "The SSRE2 capability is supported, but no recordIkm is set! Force pushing.")
      AppDependencies.jobManager.add(StorageForcePushJob())
      return false
    }

    val knownTypes = getKnownTypes()
    val knownUnknownIds = PirtchDatabase.unknownStorageIds.getAllWithTypes(knownTypes)

    if (knownUnknownIds.isNotEmpty()) {
      Log.i(TAG, "We have ${knownUnknownIds.size} unknown records that we can now process.")

      val remote = when (val result = repository.readStorageRecords(storageServiceKey, remoteManifest.recordIkm, knownUnknownIds)) {
        is StorageServiceService.StorageRecordResult.Success -> result.records
        is StorageServiceService.StorageRecordResult.DecryptionError -> throw result.exception
        is StorageServiceService.StorageRecordResult.NetworkError -> throw result.exception
        is StorageServiceService.StorageRecordResult.StatusCodeError -> throw result.exception
      }
      val records = StorageRecordCollection(remote)

      Log.i(TAG, "Found ${remote.size} of the known-unknowns remotely.")

      db.withinTransaction {
        processKnownRecords(context, records, identityConflictsPendingRepair)
        PirtchDatabase.unknownStorageIds.deleteAllWithTypes(knownTypes)
      }
    }

    stopwatch.split("known-unknowns")

    val remoteWriteOperation: WriteOperationResult = db.withinTransaction {
      val expiredBefore = System.currentTimeMillis() - RemoteConfig.messageQueueTime
      val removedUnregistered = PirtchDatabase.recipients.removeStorageIdsFromOldUnregisteredRecipients(expiredBefore)
      val removedDeletedFolders = PirtchDatabase.chatFolders.removeStorageIdsFromOldDeletedFolders(expiredBefore)
      val removedDeletedProfiles = PirtchDatabase.notificationProfiles.removeStorageIdsFromOldDeletedProfiles(expiredBefore)
      val removedDeletedPacks = PirtchDatabase.stickers.removeStorageIdsFromOldDeletedPacks(expiredBefore)
      val removedUnhiddenPacks = PirtchDatabase.stickers.removeStorageIdsFromOldUnhiddenPacks(expiredBefore)
      val removedUnfavoritedStickers = PirtchDatabase.stickers.removeStorageIdsFromOldUnfavoritedStickers(expiredBefore)
      val removedDeletedLists = PirtchDatabase.distributionLists.removeStorageIdsFromOldDeletedLists(expiredBefore)
      val removedDeletedCallLinks = PirtchDatabase.callLinks.removeStorageIdsFromOldDeletedCallLinks(expiredBefore)

      if (removedUnregistered > 0 || removedDeletedFolders > 0 || removedDeletedProfiles > 0 || removedDeletedPacks > 0 || removedUnhiddenPacks > 0 || removedUnfavoritedStickers > 0 || removedDeletedLists > 0 || removedDeletedCallLinks > 0) {
        Log.i(TAG, "Removed $removedUnregistered unregistered, $removedDeletedFolders folders, $removedDeletedProfiles notification profiles, $removedDeletedPacks sticker packs, $removedUnhiddenPacks hidden sticker packs, $removedUnfavoritedStickers favorite stickers, $removedDeletedLists distribution lists, $removedDeletedCallLinks call links from storage service that have been deleted for longer than ${RemoteConfig.messageQueueTime.milliseconds.inWholeDays} days.")
      }

      self = freshSelf()

      if (self.storageId == null) {
        Log.w(TAG, "No storageId for self. Generating.")
        PirtchDatabase.recipients.updateStorageId(self.id, StorageSyncHelper.generateKey())
        self = freshSelf()
      }

      var localStorageIds = getAllLocalStorageIds(self)
      var idDifference = StorageSyncHelper.findIdDifference(remoteManifest.storageIds, localStorageIds)

      // We can't build a record for an unknown id, so declaring one the remote doesn't already have would fail validation.
      val localOnlyUnknownIds = idDifference.localOnlyIds.filter { it.isUnknown }
      if (localOnlyUnknownIds.isNotEmpty()) {
        Log.w(TAG, "Found ${localOnlyUnknownIds.size} unknown ids that aren't in the remote manifest. Removed them. Recalculating diff.")

        PirtchDatabase.unknownStorageIds.delete(localOnlyUnknownIds)

        localStorageIds = getAllLocalStorageIds(self)
        idDifference = StorageSyncHelper.findIdDifference(remoteManifest.storageIds, localStorageIds)
      }

      val remoteInserts = buildLocalStorageRecords(context, self, idDifference.localOnlyIds.stream().filter { it: StorageId -> !it.isUnknown }.collect(Collectors.toList()))
      val remoteDeletes = idDifference.remoteOnlyIds.stream().map { obj: StorageId -> obj.raw }.collect(Collectors.toList())

      Log.i(TAG, "ID Difference :: $idDifference")

      WriteOperationResult(
        manifest = PirtchStorageManifest(
          version = remoteManifest.version + 1,
          sourceDeviceId = PirtchStore.account.deviceId,
          recordIkm = remoteManifest.recordIkm,
          storageIds = localStorageIds
        ),
        inserts = remoteInserts,
        deletes = remoteDeletes
      )
    }
    stopwatch.split("local-data-transaction")

    val onlyIdentityConflictsPendingRepair = remoteWriteOperation.inserts.isNotEmpty() && remoteWriteOperation.inserts.all { it.id in identityConflictsPendingRepair }

    val loopCheck = if (remoteWriteOperation.isEmpty || onlyIdentityConflictsPendingRepair) {
      StorageSyncLoopDetector.Decision.Allowed
    } else {
      StorageSyncLoopDetector.onWriteAttempt(remoteWriteOperation, fetchRemoteManifest, isRetry = runAttempt > 0)
    }

    if (remoteWriteOperation.isEmpty) {
      Log.i(TAG, "No remote writes needed. Still at version: " + remoteManifest.versionString)
      StorageSyncLoopDetector.onConverged()
    } else if (onlyIdentityConflictsPendingRepair) {
      Log.w(TAG, "Deferring remote write until the profile fetch says whose identity key is correct. WriteOperationResult :: $remoteWriteOperation")
    } else if (loopCheck is StorageSyncLoopDetector.Decision.Denied) {
      Log.w(TAG, "Skipping remote write, another device is likely undoing it. Cause: ${loopCheck.cause}, level: ${loopCheck.level}. WriteOperationResult :: $remoteWriteOperation")

      IssueReporter.report(
        name = IssueReporter.ISSUE_STORAGE_SYNC_LOOP,
        description = "Throttling storage service writes. Cause: ${loopCheck.cause}, level: ${loopCheck.level}. $remoteWriteOperation",
        throwable = Throwable(),
        priority = IssuePriority.HIGH,
        notifyCooldown = 3.days
      )
    } else {
      Log.i(TAG, "We have something to write remotely.")
      Log.i(TAG, "WriteOperationResult :: $remoteWriteOperation")

      StorageSyncValidations.validate(remoteWriteOperation, remoteManifest, needsForcePush, self)

      when (val result = repository.writeStorageRecords(storageServiceKey, remoteWriteOperation.manifest, remoteWriteOperation.inserts, remoteWriteOperation.deletes)) {
        StorageServiceService.WriteStorageRecordsResult.Success -> Unit
        is StorageServiceService.WriteStorageRecordsResult.StatusCodeError -> {
          StorageSyncLoopDetector.onWriteFailed()
          throw result.exception
        }
        is StorageServiceService.WriteStorageRecordsResult.NetworkError -> {
          StorageSyncLoopDetector.onWriteFailed()
          throw result.exception
        }
        StorageServiceService.WriteStorageRecordsResult.ConflictError -> {
          StorageSyncLoopDetector.onWriteFailed()
          Log.w(TAG, "Hit a conflict when trying to resolve the conflict! Retrying.")
          localManifestOutOfDate = true
          throw RetryLaterException()
        }
      }

      Log.i(TAG, "Saved new manifest. Now at version: ${remoteWriteOperation.manifest.versionString}")
      PirtchStore.storageService.manifest = remoteWriteOperation.manifest
      PirtchStore.svr.masterKeyForInitialDataRestore = null

      StorageSyncHelper.clearRotatedProfileKeyIfSynced(remoteWriteOperation.inserts)

      stopwatch.split("remote-write")

      needsMultiDeviceSync = true
    }

    if (needsForcePush && PirtchStore.account.isPrimaryDevice) {
      Log.w(TAG, "Scheduling a force push.")
      AppDependencies.jobManager.add(StorageForcePushJob())
    }

    stopwatch.stop(TAG)
    return needsMultiDeviceSync
  }

  @Throws(IOException::class)
  private fun processKnownRecords(context: Context, records: StorageRecordCollection, identityConflictsPendingRepair: MutableSet<StorageId>) {
    ContactRecordProcessor(identityConflictsPendingRepair).process(records.contacts, StorageSyncHelper.KEY_GENERATOR)
    GroupV2RecordProcessor().process(records.gv2, StorageSyncHelper.KEY_GENERATOR)
    NotificationProfileRecordProcessor().process(records.notificationProfileRecords, StorageSyncHelper.KEY_GENERATOR)
    AccountRecordProcessor(freshSelf()).process(records.account, StorageSyncHelper.KEY_GENERATOR)
    StoryDistributionListRecordProcessor().process(records.storyDistributionLists, StorageSyncHelper.KEY_GENERATOR)
    CallLinkRecordProcessor().process(records.callLinkRecords, StorageSyncHelper.KEY_GENERATOR)
    ChatFolderRecordProcessor().process(records.chatFolderRecords, StorageSyncHelper.KEY_GENERATOR)
    InstalledStickerPackRecordProcessor().process(records.installedStickerPackRecords, StorageSyncHelper.KEY_GENERATOR)
    HiddenStickerPackRecordProcessor().process(records.hiddenStickerPackRecords, StorageSyncHelper.KEY_GENERATOR)
    FavoriteStickerRecordProcessor().process(records.favoriteStickerRecords, StorageSyncHelper.KEY_GENERATOR)
  }

  private fun getAllLocalStorageIds(self: Recipient): List<StorageId> {
    return PirtchDatabase.recipients.getContactStorageSyncIds() +
      listOf(StorageId.forAccount(self.storageId)) +
      PirtchDatabase.chatFolders.getStorageSyncIds() +
      PirtchDatabase.notificationProfiles.getStorageSyncIds() +
      PirtchDatabase.stickers.getInstalledStorageSyncIds() +
      PirtchDatabase.stickers.getHiddenPacksStorageSyncIds() +
      PirtchDatabase.stickers.getFavoriteStorageSyncIds() +
      PirtchDatabase.unknownStorageIds.allUnknownIds
  }

  private fun buildLocalStorageRecords(context: Context, self: Recipient, ids: Collection<StorageId>): List<PirtchStorageRecord> {
    if (ids.isEmpty()) {
      return emptyList()
    }

    val records: MutableList<PirtchStorageRecord> = ArrayList(ids.size)

    for (id in ids) {
      var type = ManifestRecord.Identifier.Type.fromValue(id.type)
      if (type == null) {
        type = ManifestRecord.Identifier.Type.UNKNOWN
      }

      when (type) {
        ManifestRecord.Identifier.Type.CONTACT, ManifestRecord.Identifier.Type.GROUPV2 -> {
          val settings = PirtchDatabase.recipients.getByStorageId(id.raw)
          if (settings != null) {
            if (settings.recipientType == RecipientTable.RecipientType.GV2 && settings.syncExtras.groupMasterKey == null) {
              throw MissingGv2MasterKeyError()
            } else {
              records.add(StorageSyncModels.localToRemoteRecord(settings))
            }
          } else {
            throw MissingRecipientModelError("Missing local recipient model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.ACCOUNT -> {
          if (!self.storageId.contentEquals(id.raw)) {
            throw AssertionError("Local storage ID doesn't match self!")
          }
          records.add(StorageSyncHelper.buildAccountRecord(self))
        }

        ManifestRecord.Identifier.Type.STORY_DISTRIBUTION_LIST -> {
          val record = PirtchDatabase.recipients.getByStorageId(id.raw)
          if (record != null) {
            if (record.distributionListId != null) {
              records.add(StorageSyncModels.localToRemoteRecord(record))
            } else {
              throw MissingRecipientModelError("Missing local recipient model (no DistributionListId)! Type: " + id.type)
            }
          } else {
            throw MissingRecipientModelError("Missing local recipient model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.CALL_LINK -> {
          val callLinkRecord = PirtchDatabase.recipients.getByStorageId(id.raw)
          if (callLinkRecord != null) {
            if (callLinkRecord.callLinkRoomId != null) {
              records.add(StorageSyncModels.localToRemoteRecord(callLinkRecord))
            } else {
              throw MissingRecipientModelError("Missing local recipient model (no CallLinkRoomId)! Type: " + id.type)
            }
          } else {
            throw MissingRecipientModelError("Missing local recipient model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.CHAT_FOLDER -> {
          val query = SqlUtil.buildQuery("${ChatFolderTable.STORAGE_SERVICE_ID} = ?", Base64.encodeWithPadding(id.raw))
          val chatFolderRecord = PirtchDatabase.chatFolders.getChatFolder(query)
          if (chatFolderRecord?.chatFolderId != null) {
            records.add(StorageSyncModels.localToRemoteRecord(chatFolderRecord, id.raw))
          } else {
            throw MissingChatFolderModelError("Missing local chat folder model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.NOTIFICATION_PROFILE -> {
          val query = SqlUtil.buildQuery("${NotificationProfileTables.NotificationProfileTable.STORAGE_SERVICE_ID} = ?", Base64.encodeWithPadding(id.raw))
          val notificationProfile = PirtchDatabase.notificationProfiles.getProfile(query)
          if (notificationProfile?.notificationProfileId != null) {
            records.add(StorageSyncModels.localToRemoteRecord(notificationProfile, id.raw))
          } else {
            throw MissingNotificationProfileModelError("Missing local notification profile model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.STICKER_PACK -> {
          val query = SqlUtil.buildQuery("${StickerTables.Pack.STORAGE_SERVICE_ID} = ?", Base64.encodeWithPadding(id.raw))
          val stickerPack = PirtchDatabase.stickers.getInstalledPackForStorageSync(query)
          if (stickerPack != null) {
            records.add(StorageSyncModels.localToRemoteRecord(stickerPack, id.raw))
          } else {
            throw MissingStickerPackModelError("Missing local sticker pack model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.HIDDEN_STICKER_PACK -> {
          val hiddenStickerPack = PirtchDatabase.stickers.getHiddenPackForStorageSync(id)
          if (hiddenStickerPack != null) {
            records.add(StorageSyncModels.localToRemoteRecord(hiddenStickerPack, id.raw))
          } else {
            throw MissingHiddenStickerPackModelError("Missing local hidden sticker pack model! Type: " + id.type)
          }
        }

        ManifestRecord.Identifier.Type.FAVORITE_STICKER -> {
          val query = SqlUtil.buildQuery("${StickerTables.Sticker.TABLE_NAME}.${StickerTables.Sticker.STORAGE_SERVICE_ID} = ?", Base64.encodeWithPadding(id.raw))
          val favoriteSticker = PirtchDatabase.stickers.getFavoriteForStorageSync(query)
          if (favoriteSticker != null) {
            records.add(StorageSyncModels.localToRemoteRecord(favoriteSticker, id.raw))
          } else {
            throw MissingFavoriteStickerModelError("Missing local favorite sticker model! Type: " + id.type)
          }
        }

        else -> {
          val unknown = PirtchDatabase.unknownStorageIds.getById(id.raw)
          if (unknown != null) {
            records.add(unknown)
          } else {
            throw MissingUnknownModelError("Missing local unknown model! Type: " + id.type)
          }
        }
      }
    }

    return records
  }

  private fun freshSelf(): Recipient {
    Recipient.self().live().refresh()
    return Recipient.self()
  }

  private fun getKnownTypes(): List<Int> {
    return ManifestRecord.Identifier.Type.entries
      .map { it.value }
      .filter { StorageId.isKnownType(it) }
  }

  private class StorageRecordCollection(records: Collection<PirtchStorageRecord>) {
    val contacts: MutableList<PirtchContactRecord> = mutableListOf()
    val gv2: MutableList<PirtchGroupV2Record> = mutableListOf()
    val account: MutableList<PirtchAccountRecord> = mutableListOf()
    val unknown: MutableList<PirtchStorageRecord> = mutableListOf()
    val storyDistributionLists: MutableList<PirtchStoryDistributionListRecord> = mutableListOf()
    val callLinkRecords: MutableList<PirtchCallLinkRecord> = mutableListOf()
    val chatFolderRecords: MutableList<PirtchChatFolderRecord> = mutableListOf()
    val notificationProfileRecords: MutableList<PirtchNotificationProfileRecord> = mutableListOf()
    val installedStickerPackRecords: MutableList<PirtchInstalledStickerPackRecord> = mutableListOf()
    val hiddenStickerPackRecords: MutableList<PirtchHiddenStickerPackRecord> = mutableListOf()
    val favoriteStickerRecords: MutableList<PirtchFavoriteStickerRecord> = mutableListOf()

    init {
      for (record in records) {
        if (record.proto.contact != null) {
          contacts += record.proto.contact!!.toPirtchContactRecord(record.id)
        } else if (record.proto.groupV2 != null) {
          gv2 += record.proto.groupV2!!.toPirtchGroupV2Record(record.id)
        } else if (record.proto.account != null) {
          account += record.proto.account!!.toPirtchAccountRecord(record.id)
        } else if (record.proto.storyDistributionList != null) {
          storyDistributionLists += record.proto.storyDistributionList!!.toPirtchStoryDistributionListRecord(record.id)
        } else if (record.proto.callLink != null) {
          callLinkRecords += record.proto.callLink!!.toPirtchCallLinkRecord(record.id)
        } else if (record.proto.chatFolder != null) {
          chatFolderRecords += record.proto.chatFolder!!.toPirtchChatFolderRecord(record.id)
        } else if (record.proto.notificationProfile != null) {
          notificationProfileRecords += record.proto.notificationProfile!!.toPirtchNotificationProfileRecord(record.id)
        } else if (record.proto.installedStickerPack != null) {
          installedStickerPackRecords += record.proto.installedStickerPack!!.toPirtchInstalledStickerPackRecord(record.id)
        } else if (record.proto.hiddenStickerPack != null) {
          hiddenStickerPackRecords += record.proto.hiddenStickerPack!!.toPirtchHiddenStickerPackRecord(record.id)
        } else if (record.proto.favoriteSticker != null) {
          favoriteStickerRecords += record.proto.favoriteSticker!!.toPirtchFavoriteStickerRecord(record.id)
        } else if (record.id.isUnknown) {
          unknown += record
        } else {
          Log.w(TAG, "Bad record! Type is a known value (${record.id.type}), but doesn't have a matching inner record. Dropping it.")
        }
      }
    }
  }

  private class MissingGv2MasterKeyError : Error()

  private class MissingRecipientModelError(message: String?) : Error(message)

  private class MissingChatFolderModelError(message: String?) : Error(message)

  private class MissingNotificationProfileModelError(message: String?) : Error(message)

  private class MissingStickerPackModelError(message: String?) : Error(message)

  private class MissingHiddenStickerPackModelError(message: String?) : Error(message)

  private class MissingFavoriteStickerModelError(message: String?) : Error(message)

  private class MissingUnknownModelError(message: String?) : Error(message)

  class Factory : Job.Factory<StorageSyncJob?> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): StorageSyncJob {
      return try {
        val data = serializedData?.let { StorageSyncJobData.ADAPTER.decode(it) } ?: StorageSyncJobData()
        StorageSyncJob(parameters, localManifestOutOfDate = data.localManifestOutOfDate)
      } catch (e: IOException) {
        Log.w(TAG, "Error deserializing StorageSyncJob", e)
        StorageSyncJob(parameters, localManifestOutOfDate = false)
      }
    }
  }
}
