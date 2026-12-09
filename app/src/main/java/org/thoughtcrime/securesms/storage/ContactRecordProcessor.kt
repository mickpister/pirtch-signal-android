package org.thoughtcrime.securesms.storage

import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.ServiceId.PNI
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.isEmpty
import org.pirtch.core.util.isNotEmpty
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.nullIfBlank
import org.pirtch.core.util.nullIfEmpty
import org.thoughtcrime.securesms.crypto.ProfileKeyUtil
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.jobs.RetrieveProfileJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.releasechannel.ReleaseChannel
import org.thoughtcrime.securesms.storage.StorageSyncModels.localToRemoteRecord
import org.whispersystems.pirtchservice.api.storage.PirtchContactRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.storage.pirtchAci
import org.whispersystems.pirtchservice.api.storage.pirtchPni
import org.whispersystems.pirtchservice.api.storage.toPirtchContactRecord
import org.whispersystems.pirtchservice.internal.storage.protos.ContactRecord.IdentityState
import java.io.IOException
import java.util.Optional
import java.util.regex.Pattern

/**
 * Record processor for [PirtchContactRecord].
 * Handles merging and updating our local store when processing remote contact storage records.
 *
 * @param identityConflictsPendingRepair Populated with storage ids where the only difference is identity key
 */
class ContactRecordProcessor(
  private val selfAci: ACI?,
  private val selfPni: PNI?,
  private val selfE164: String?,
  private val recipientTable: RecipientTable,
  val identityConflictsPendingRepair: MutableSet<StorageId>
) : DefaultStorageRecordProcessor<PirtchContactRecord>() {

  companion object {
    private val TAG = Log.tag(ContactRecordProcessor::class.java)

    private val E164_PATTERN: Pattern = Pattern.compile("^\\+[1-9]\\d{6,18}$")

    private fun isValidE164(value: String): Boolean {
      return E164_PATTERN.matcher(value).matches()
    }
  }

  private var rotateProfileKeyOnBlock = true

  constructor(identityConflictsPendingRepair: MutableSet<StorageId>) : this(
    selfAci = PirtchStore.account.aci,
    selfPni = PirtchStore.account.pni,
    selfE164 = PirtchStore.account.e164,
    recipientTable = PirtchDatabase.recipients,
    identityConflictsPendingRepair = identityConflictsPendingRepair
  )

  /**
   * For contact records specifically, we have some extra work that needs to be done before we process all of the records.
   *
   * We have to find all unregistered ACI-only records and split them into two separate contact rows locally, if necessary.
   * The reasons are nuanced, but the TL;DR is that we want to split unregistered users into separate rows so that a user
   * could re-register and get a different ACI.
   */
  @Throws(IOException::class)
  override fun process(remoteRecords: Collection<PirtchContactRecord>, keyGenerator: StorageKeyGenerator) {
    val unregisteredAciOnly: MutableList<PirtchContactRecord> = ArrayList()

    for (remoteRecord in remoteRecords) {
      if (isInvalid(remoteRecord)) {
        continue
      }

      if (remoteRecord.proto.unregisteredAtTimestamp > 0 && remoteRecord.proto.pirtchAci != null && remoteRecord.proto.pirtchPni == null && remoteRecord.proto.e164.isBlank()) {
        unregisteredAciOnly.add(remoteRecord)
      }
    }

    if (unregisteredAciOnly.size > 0) {
      for (aciOnly in unregisteredAciOnly) {
        PirtchDatabase.recipients.splitForStorageSyncIfNecessary(aciOnly.proto.pirtchAci!!)
      }
    }

    super.process(remoteRecords, keyGenerator)
  }

  /**
   * Error cases:
   * - You can't have a contact record without an ACI or PNI.
   * - You can't have a contact record for yourself. That should be an account record.
   *
   * Note: This method could be written more succinctly, but the logs are useful :)
   */
  override fun isInvalid(remote: PirtchContactRecord): Boolean {
    val hasAci = remote.proto.pirtchAci?.isValid == true
    val hasPni = remote.proto.pirtchPni?.isValid == true

    if (!hasAci && !hasPni) {
      Log.w(TAG, "Found a ContactRecord with neither an ACI nor a PNI -- marking as invalid.")
      return true
    } else if (
      selfAci != null &&
      selfAci == remote.proto.pirtchAci ||
      (selfPni != null && selfPni == remote.proto.pirtchPni) ||
      (selfE164 != null && remote.proto.e164.isNotBlank() && remote.proto.e164 == selfE164)
    ) {
      Log.w(TAG, "Found a ContactRecord for ourselves -- marking as invalid.")
      return true
    } else if (remote.proto.pirtchAci == ReleaseChannel.DESKTOP_RELEASE_NOTES_ACI) {
      Log.w(TAG, "Found a ContactRecord for Desktop's release notes chat -- marking as invalid.")
      return true
    } else if (remote.proto.e164.isNotBlank() && !isValidE164(remote.proto.e164)) {
      Log.w(TAG, "Found a record with an invalid E164. Marking as invalid.")
      return true
    } else {
      return false
    }
  }

  override fun describeRecord(record: PirtchContactRecord): String {
    return "[${record.proto.pirtchAci ?: record.proto.pirtchPni}]"
  }

  override fun getMatching(remote: PirtchContactRecord, keyGenerator: StorageKeyGenerator): Optional<PirtchContactRecord> {
    var found: Optional<RecipientId> = remote.proto.pirtchAci?.let { recipientTable.getByAci(it) } ?: Optional.empty()

    if (found.isEmpty && remote.proto.e164.isNotBlank()) {
      found = recipientTable.getByE164(remote.proto.e164)
    }

    if (found.isEmpty && remote.proto.pirtchPni != null) {
      found = recipientTable.getByPni(remote.proto.pirtchPni!!)
    }

    return found
      .map { recipientTable.getRecordForSync(it)!! }
      .map { settings: RecipientRecord ->
        if (settings.storageId != null) {
          return@map localToRemoteRecord(settings)
        } else {
          Log.w(TAG, "Newly discovering a registered user via storage service. Saving a storageId for them.")
          recipientTable.updateStorageId(settings.id, keyGenerator.generate())

          val updatedSettings = recipientTable.getRecordForSync(settings.id)!!
          return@map localToRemoteRecord(updatedSettings)
        }
      }
      .map { record -> PirtchContactRecord(record.id, record.proto.contact!!) }
  }

  override fun merge(remote: PirtchContactRecord, local: PirtchContactRecord, keyGenerator: StorageKeyGenerator): PirtchContactRecord {
    val mergedProfileGivenName: String
    val mergedProfileFamilyName: String

    val localAci = local.proto.pirtchAci
    val localPni = local.proto.pirtchPni

    val remoteAci = remote.proto.pirtchAci
    val remotePni = remote.proto.pirtchPni

    if (remote.proto.givenName.isNotBlank() || remote.proto.familyName.isNotBlank()) {
      mergedProfileGivenName = remote.proto.givenName
      mergedProfileFamilyName = remote.proto.familyName
    } else {
      mergedProfileGivenName = local.proto.givenName
      mergedProfileFamilyName = local.proto.familyName
    }

    val mergedIdentityState: IdentityState
    val mergedIdentityKey: ByteArray?

    val identityKeysExistsAndConflict = remote.proto.identityKey.isNotEmpty() && local.proto.identityKey.isNotEmpty() && remote.proto.identityKey != local.proto.identityKey
    val conflictAci = localAci ?: remoteAci
    val unrepairableIdentityKeyConflict = identityKeysExistsAndConflict && conflictAci == null

    if ((remote.proto.identityState != local.proto.identityState && remote.proto.identityKey.isNotEmpty()) ||
      (remote.proto.identityKey.isNotEmpty() && local.proto.identityKey.isEmpty()) ||
      (remote.proto.identityKey.isNotEmpty() && local.proto.unregisteredAtTimestamp > 0) ||
      (unrepairableIdentityKeyConflict && !PirtchStore.account.isPrimaryDevice)
    ) {
      mergedIdentityState = remote.proto.identityState
      mergedIdentityKey = remote.proto.identityKey.takeIf { it.isNotEmpty() }?.toByteArray()
    } else {
      mergedIdentityState = local.proto.identityState
      mergedIdentityKey = local.proto.identityKey.takeIf { it.isNotEmpty() }?.toByteArray()
    }

    val mergedPni: PNI?
    val mergedE164: String?

    val e164sMatchButPnisDont = local.proto.e164.isNotBlank() &&
      local.proto.e164 == remote.proto.e164 &&
      localPni != null &&
      remotePni != null &&
      localPni != remotePni

    val pnisMatchButE164sDont = localPni != null &&
      localPni == remotePni &&
      local.proto.e164.isNotBlank() &&
      remote.proto.e164.isNotBlank() &&
      local.proto.e164 != remote.proto.e164

    if (e164sMatchButPnisDont) {
      if (PirtchStore.account.isPrimaryDevice) {
        Log.w(TAG, "Matching E164s, but the PNIs differ! Trusting our local pair.")
        // TODO [pnp] Schedule CDS fetch?
        mergedPni = localPni
        mergedE164 = local.proto.e164
      } else {
        Log.w(TAG, "Matching E164s, but the PNIs differ! Linked device — trusting the remote pair.")
        mergedPni = remotePni
        mergedE164 = remote.proto.e164
      }
    } else if (pnisMatchButE164sDont) {
      if (PirtchStore.account.isPrimaryDevice) {
        Log.w(TAG, "Matching PNIs, but the E164s differ! Trusting our local pair.")
        // TODO [pnp] Schedule CDS fetch?
        mergedPni = localPni
        mergedE164 = local.proto.e164
      } else {
        Log.w(TAG, "Matching PNIs, but the E164s differ! Linked device — trusting the remote pair.")
        mergedPni = remotePni
        mergedE164 = remote.proto.e164
      }
    } else {
      mergedPni = remotePni ?: localPni
      mergedE164 = remote.proto.e164.nullIfBlank() ?: local.proto.e164.nullIfBlank()
    }

    if (identityKeysExistsAndConflict) {
      if (conflictAci != null) {
        Log.w(TAG, "Identity keys conflict for $conflictAci. Enqueueing a profile fetch.")
        PirtchDatabase.runPostSuccessfulTransaction {
          RetrieveProfileJob.enqueueToResolveIdentityKeyConflict(Recipient.trustedPush(conflictAci, mergedPni, mergedE164).id)
        }
      } else {
        Log.w(TAG, "Identity keys conflict for $localPni. No ACI, so no profile fetch is possible.")
      }
    } else if (mergedIdentityKey != null && remote.proto.identityKey.isEmpty()) {
      Log.w(TAG, "Remote identity key is missing for ${localAci ?: localPni}. Keeping ours.")
    }

    val merged = PirtchContactRecord.newBuilder(remote.serializedUnknowns).apply {
      e164 = mergedE164 ?: ""
      aciBinary = local.proto.aciBinary.nullIfEmpty() ?: remote.proto.aciBinary
      aci = ""
      pniBinary = mergedPni?.toByteStringWithoutPrefix() ?: byteArrayOf().toByteString()
      pni = ""
      givenName = mergedProfileGivenName
      familyName = mergedProfileFamilyName
      profileKey = remote.proto.profileKey.nullIfEmpty()?.takeIf { ProfileKeyUtil.profileKeyOrNull(it.toByteArray()) != null } ?: local.proto.profileKey
      username = remote.proto.username.nullIfBlank() ?: local.proto.username
      identityState = mergedIdentityState
      identityKey = mergedIdentityKey?.toByteString() ?: ByteString.EMPTY
      blocked = remote.proto.blocked
      blockedAtTimestamp = remote.proto.blockedAtTimestamp
      whitelisted = remote.proto.whitelisted
      archived = remote.proto.archived
      markedUnread = remote.proto.markedUnread
      mutedUntilTimestamp = remote.proto.mutedUntilTimestamp
      hideStory = remote.proto.hideStory
      unregisteredAtTimestamp = remote.proto.unregisteredAtTimestamp
      hidden = remote.proto.hidden
      hiddenAtTimestamp = remote.proto.hiddenAtTimestamp
      systemGivenName = if (PirtchStore.account.isPrimaryDevice) local.proto.systemGivenName else remote.proto.systemGivenName
      systemFamilyName = if (PirtchStore.account.isPrimaryDevice) local.proto.systemFamilyName else remote.proto.systemFamilyName
      systemNickname = remote.proto.systemNickname
      nickname = remote.proto.nickname
      pniSignatureVerified = (remote.proto.pniSignatureVerified || local.proto.pniSignatureVerified) && mergedPni?.isValid == true
      note = remote.proto.note.nullIfBlank() ?: ""
      sharedName = remote.proto.sharedName
      avatarColor = if (PirtchStore.account.isPrimaryDevice) local.proto.avatarColor else remote.proto.avatarColor
      notifyForCallsIfMuted = StorageSyncHelper.getOptionalBool(remote.proto.notifyForCallsIfMuted, local.proto.notifyForCallsIfMuted)
      showUnreadReminders = StorageSyncHelper.getOptionalBool(remote.proto.showUnreadReminders, local.proto.showUnreadReminders)
    }.build().toPirtchContactRecord(StorageId.forContact(keyGenerator.generate()))

    val matchesRemote = doParamsMatch(remote, merged)
    val matchesLocal = doParamsMatch(local, merged)

    return if (matchesRemote) {
      remote
    } else if (matchesLocal) {
      if (identityKeysExistsAndConflict && conflictAci != null) {
        identityConflictsPendingRepair += local.id
      }
      local
    } else {
      merged
    }
  }

  override fun insertLocal(record: PirtchContactRecord) {
    val profileKeyRotated = recipientTable.applyStorageSyncContactInsert(record, rotateProfileKeyOnBlock)
    if (profileKeyRotated) {
      rotateProfileKeyOnBlock = false
    }
  }

  override fun updateLocal(update: StorageRecordUpdate<PirtchContactRecord>) {
    val profileKeyRotated = recipientTable.applyStorageSyncContactUpdate(update, rotateProfileKeyOnBlock)
    if (profileKeyRotated) {
      rotateProfileKeyOnBlock = false
    }
  }

  override fun compare(lhs: PirtchContactRecord, rhs: PirtchContactRecord): Int {
    return if (
      (lhs.proto.pirtchAci != null && lhs.proto.aci == rhs.proto.aci && lhs.proto.aciBinary == rhs.proto.aciBinary) ||
      (lhs.proto.e164.isNotBlank() && lhs.proto.e164 == rhs.proto.e164) ||
      (lhs.proto.pirtchPni != null && lhs.proto.pni == rhs.proto.pni && lhs.proto.pniBinary == rhs.proto.pniBinary)
    ) {
      0
    } else {
      1
    }
  }
}
