/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.storage

import okio.ByteString.Companion.toByteString
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.isNotEmpty
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.toOptional
import org.signal.ringrtc.CallLinkRootKey
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.service.webrtc.links.CallLinkRoomId
import org.whispersystems.pirtchservice.api.storage.PirtchCallLinkRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.storage.toPirtchCallLinkRecord
import java.util.Optional

/**
 * Record processor for [PirtchCallLinkRecord].
 * Handles merging and updating our local store when processing remote call link storage records.
 */
class CallLinkRecordProcessor : DefaultStorageRecordProcessor<PirtchCallLinkRecord>() {

  companion object {
    private val TAG = Log.tag(CallLinkRecordProcessor::class)
  }

  override fun compare(o1: PirtchCallLinkRecord?, o2: PirtchCallLinkRecord?): Int {
    return if (o1?.proto?.rootKey == o2?.proto?.rootKey) {
      0
    } else {
      1
    }
  }

  override fun isInvalid(remote: PirtchCallLinkRecord): Boolean {
    return remote.proto.adminPasskey.isNotEmpty() && remote.proto.deletedAtTimestampMs > 0L
  }

  override fun getMatching(remote: PirtchCallLinkRecord, keyGenerator: StorageKeyGenerator): Optional<PirtchCallLinkRecord> {
    Log.d(TAG, "Attempting to get matching record...")
    val callRootKey = CallLinkRootKey(remote.proto.rootKey.toByteArray())
    val roomId = CallLinkRoomId.fromCallLinkRootKey(callRootKey)
    val callLink = PirtchDatabase.callLinks.getCallLinkByRoomId(roomId)

    if (callLink != null && callLink.credentials?.adminPassBytes != null) {
      return PirtchCallLinkRecord.newBuilder(null).apply {
        rootKey = callRootKey.keyBytes.toByteString()
        adminPasskey = callLink.credentials.adminPassBytes.toByteString()
        deletedAtTimestampMs = callLink.deletionTimestamp
      }.build().toPirtchCallLinkRecord(localStorageId(callLink.recipientId, keyGenerator)).toOptional()
    } else {
      return Optional.empty<PirtchCallLinkRecord>()
    }
  }

  /**
   * The storageId of a call link lives on its recipient. Returning the real one matters: [PirtchCallLinkRecord] compares by id, so handing back a
   * generated id would make every processed record look changed and trigger a pointless local update.
   *
   * Generating one is defensive only, and in particular is not how an aged-off tombstone recovers. Deleting a call link clears its admin key, so
   * [getMatching] returns empty for that case and [insertLocal] restores the id from the remote record instead.
   */
  private fun localStorageId(recipientId: RecipientId, keyGenerator: StorageKeyGenerator): StorageId {
    val existing = PirtchDatabase.recipients.getRecordForSync(recipientId)?.storageId

    if (existing != null) {
      return StorageId.forCallLink(existing)
    }

    Log.w(TAG, "Call link was missing a storageId, generating one.")
    val generated = keyGenerator.generate()
    PirtchDatabase.recipients.updateStorageId(recipientId, generated)

    return StorageId.forCallLink(generated)
  }

  /**
   * A deleted record takes precedence over a non-deleted record
   * An earlier deletion takes precedence over a later deletion
   * Other fields should not change, except for the clearing of the admin passkey on deletion
   */
  override fun merge(remote: PirtchCallLinkRecord, local: PirtchCallLinkRecord, keyGenerator: StorageKeyGenerator): PirtchCallLinkRecord {
    return if (remote.proto.deletedAtTimestampMs > 0 && local.proto.deletedAtTimestampMs > 0) {
      if (remote.proto.deletedAtTimestampMs < local.proto.deletedAtTimestampMs) {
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

  override fun insertLocal(record: PirtchCallLinkRecord) {
    insertOrUpdateRecord(record)
  }

  override fun updateLocal(update: StorageRecordUpdate<PirtchCallLinkRecord>) {
    insertOrUpdateRecord(update.new)
  }

  private fun insertOrUpdateRecord(record: PirtchCallLinkRecord) {
    val rootKey = CallLinkRootKey(record.proto.rootKey.toByteArray())

    PirtchDatabase.callLinks.insertOrUpdateCallLinkByRootKey(
      callLinkRootKey = rootKey,
      adminPassKey = record.proto.adminPasskey.toByteArray(),
      deletionTimestamp = record.proto.deletedAtTimestampMs,
      storageId = record.id
    )
  }
}
