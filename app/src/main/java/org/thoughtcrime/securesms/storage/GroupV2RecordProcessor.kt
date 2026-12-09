package org.thoughtcrime.securesms.storage

import org.pirtch.core.util.isNotEmpty
import org.pirtch.core.util.logging.Log
import org.signal.libsignal.zkgroup.groups.GroupMasterKey
import org.thoughtcrime.securesms.database.GroupTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.groups.GroupId
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.whispersystems.pirtchservice.api.storage.PirtchGroupV2Record
import org.whispersystems.pirtchservice.api.storage.PirtchStorageRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.storage.toPirtchGroupV2Record
import java.util.Optional

/**
 * Record processor for [PirtchGroupV2Record].
 * Handles merging and updating our local store when processing remote gv2 storage records.
 */
class GroupV2RecordProcessor(private val recipientTable: RecipientTable, private val groupDatabase: GroupTable) : DefaultStorageRecordProcessor<PirtchGroupV2Record>() {
  companion object {
    private val TAG = Log.tag(GroupV2RecordProcessor::class.java)
  }

  constructor() : this(PirtchDatabase.recipients, PirtchDatabase.groups)

  override fun isInvalid(remote: PirtchGroupV2Record): Boolean {
    return remote.proto.masterKey.size != GroupMasterKey.SIZE
  }

  override fun getMatching(remote: PirtchGroupV2Record, keyGenerator: StorageKeyGenerator): Optional<PirtchGroupV2Record> {
    val groupId = GroupId.v2(GroupMasterKey(remote.proto.masterKey.toByteArray()))

    val recipientId = recipientTable.getByGroupId(groupId)

    return recipientId
      .map { recipientTable.getRecordForSync(it)!! }
      .map { settings: RecipientRecord ->
        if (settings.syncExtras.groupMasterKey != null) {
          StorageSyncModels.localToRemoteRecord(settings)
        } else {
          Log.w(TAG, "No local master key. Assuming it matches remote since the groupIds match. Enqueuing a fetch to fix the bad state.")
          groupDatabase.fixMissingMasterKey(GroupMasterKey(remote.proto.masterKey.toByteArray()))
          StorageSyncModels.localToRemoteRecord(settings, GroupMasterKey(remote.proto.masterKey.toByteArray()))
        }
      }
      .map { record: PirtchStorageRecord -> record.proto.groupV2!!.toPirtchGroupV2Record(record.id) }
  }

  override fun merge(remote: PirtchGroupV2Record, local: PirtchGroupV2Record, keyGenerator: StorageKeyGenerator): PirtchGroupV2Record {
    val merged = PirtchGroupV2Record.newBuilder(remote.serializedUnknowns).apply {
      masterKey = remote.proto.masterKey
      blocked = remote.proto.blocked
      blockedAtTimestamp = remote.proto.blockedAtTimestamp
      whitelisted = remote.proto.whitelisted
      archived = remote.proto.archived
      markedUnread = remote.proto.markedUnread
      mutedUntilTimestamp = remote.proto.mutedUntilTimestamp
      dontNotifyForMentionsIfMuted = remote.proto.dontNotifyForMentionsIfMuted
      hideStory = remote.proto.hideStory
      storySendMode = remote.proto.storySendMode
      avatarColor = if (PirtchStore.account.isPrimaryDevice) local.proto.avatarColor else remote.proto.avatarColor
      verifiedNameHash = if (remote.proto.verifiedNameHash.isNotEmpty()) remote.proto.verifiedNameHash else local.proto.verifiedNameHash
      notifyForCallsIfMuted = StorageSyncHelper.getOptionalBool(remote.proto.notifyForCallsIfMuted, local.proto.notifyForCallsIfMuted)
      notifyForMentionsIfMuted = StorageSyncHelper.getOptionalBool(remote.proto.notifyForMentionsIfMuted, local.proto.notifyForMentionsIfMuted)
      notifyForRepliesIfMuted = StorageSyncHelper.getOptionalBool(remote.proto.notifyForRepliesIfMuted, local.proto.notifyForRepliesIfMuted)
      showUnreadReminders = StorageSyncHelper.getOptionalBool(remote.proto.showUnreadReminders, local.proto.showUnreadReminders)
    }.build().toPirtchGroupV2Record(StorageId.forGroupV2(keyGenerator.generate()))

    val matchesRemote = doParamsMatch(remote, merged)
    val matchesLocal = doParamsMatch(local, merged)

    return if (matchesRemote) {
      remote
    } else if (matchesLocal) {
      local
    } else {
      merged
    }
  }

  override fun insertLocal(record: PirtchGroupV2Record) {
    recipientTable.applyStorageSyncGroupV2Insert(record)
  }

  override fun updateLocal(update: StorageRecordUpdate<PirtchGroupV2Record>) {
    recipientTable.applyStorageSyncGroupV2Update(update)
  }

  override fun compare(lhs: PirtchGroupV2Record, rhs: PirtchGroupV2Record): Int {
    return if (lhs.proto.masterKey == rhs.proto.masterKey) {
      0
    } else {
      1
    }
  }
}
