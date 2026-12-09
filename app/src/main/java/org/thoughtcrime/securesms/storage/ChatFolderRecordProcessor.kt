package org.thoughtcrime.securesms.storage

import org.pirtch.core.database.SqlUtil
import org.pirtch.core.models.ServiceId
import org.pirtch.core.util.UuidUtil
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFolderId
import org.thoughtcrime.securesms.database.ChatFolderTables
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.whispersystems.pirtchservice.api.storage.PirtchChatFolderRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.util.OptionalUtil.asOptional
import org.whispersystems.pirtchservice.internal.storage.protos.ChatFolderRecord
import org.whispersystems.pirtchservice.internal.storage.protos.Recipient
import java.util.Optional
import java.util.UUID

/**
 * Record processor for [PirtchChatFolderRecord].
 * Handles merging and updating our local store when processing remote chat folder storage records.
 */
class ChatFolderRecordProcessor : DefaultStorageRecordProcessor<PirtchChatFolderRecord>() {

  companion object {
    private val TAG = Log.tag(ChatFolderRecordProcessor::class)
  }

  override fun compare(o1: PirtchChatFolderRecord, o2: PirtchChatFolderRecord): Int {
    return if (o1.proto.identifier == o2.proto.identifier) {
      0
    } else {
      1
    }
  }

  /**
   * Folders must have a valid identifier and known folder type
   * Custom chat folders must have a name.
   * If a folder is deleted, it must have a -1 position
   * If a folder is not deleted, it must have a non-negative position
   * All recipients must have a valid serviceId
   */
  override fun isInvalid(remote: PirtchChatFolderRecord): Boolean {
    return UuidUtil.parseOrNull(remote.proto.identifier) == null ||
      remote.proto.folderType == ChatFolderRecord.FolderType.UNKNOWN ||
      (remote.proto.folderType == ChatFolderRecord.FolderType.CUSTOM && remote.proto.name.isEmpty()) ||
      (remote.proto.deletedAtTimestampMs > 0 && remote.proto.position != -1) ||
      (remote.proto.deletedAtTimestampMs == 0L && remote.proto.position < 0) ||
      containsInvalidServiceId(remote.proto.includedRecipients) ||
      containsInvalidServiceId(remote.proto.excludedRecipients)
  }

  override fun getMatching(remote: PirtchChatFolderRecord, keyGenerator: StorageKeyGenerator): Optional<PirtchChatFolderRecord> {
    Log.d(TAG, "Attempting to get matching record...")
    val uuid: UUID = UuidUtil.parseOrThrow(remote.proto.identifier)
    val query = SqlUtil.buildQuery("${ChatFolderTables.ChatFolderTable.CHAT_FOLDER_ID} = ?", ChatFolderId.from(uuid))
    val folder = PirtchDatabase.chatFolders.getChatFolder(query)

    return if (folder?.storageServiceId != null) {
      StorageSyncModels.localToRemoteChatFolder(folder, folder.storageServiceId.raw).asOptional()
    } else if (folder != null) {
      Log.d(TAG, "Folder was missing a storage service id, generating one")
      val storageId = StorageId.forChatFolder(keyGenerator.generate())
      PirtchDatabase.chatFolders.applyStorageIdUpdate(folder.chatFolderId, storageId)
      StorageSyncModels.localToRemoteChatFolder(folder, storageId.raw).asOptional()
    } else {
      Log.d(TAG, "Could not find a matching record. Returning an empty.")
      Optional.empty<PirtchChatFolderRecord>()
    }
  }

  /**
   * A deleted record takes precedence over a non-deleted record
   * while an earlier deletion takes precedence over a later deletion
   */
  override fun merge(remote: PirtchChatFolderRecord, local: PirtchChatFolderRecord, keyGenerator: StorageKeyGenerator): PirtchChatFolderRecord {
    return if (remote.proto.deletedAtTimestampMs > 0 && local.proto.deletedAtTimestampMs > 0) {
      if (remote.proto.deletedAtTimestampMs <= local.proto.deletedAtTimestampMs) {
        remote
      } else {
        local
      }
    } else if (remote.proto.deletedAtTimestampMs > 0) {
      remote
    } else if (local.proto.deletedAtTimestampMs > 0) {
      local
    } else {
      remote
    }
  }

  override fun insertLocal(record: PirtchChatFolderRecord) {
    PirtchDatabase.chatFolders.insertChatFolderFromStorageSync(record)
  }

  override fun updateLocal(update: StorageRecordUpdate<PirtchChatFolderRecord>) {
    PirtchDatabase.chatFolders.updateChatFolderFromStorageSync(update.new)
  }

  private fun containsInvalidServiceId(recipients: List<Recipient>): Boolean {
    return recipients.any { recipient ->
      recipient.contact != null && ServiceId.parseOrNull(recipient.contact!!.serviceId, recipient.contact!!.serviceIdBinary) == null
    }
  }
}
