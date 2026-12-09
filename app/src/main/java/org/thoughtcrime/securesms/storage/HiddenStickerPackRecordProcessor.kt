/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.storage

import org.pirtch.core.util.Hex
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.StickerPackId
import org.whispersystems.pirtchservice.api.storage.PirtchHiddenStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.util.OptionalUtil.asOptional
import java.util.Optional

/**
 * Record processor for [PirtchHiddenStickerPackRecord].
 * Handles merging and updating our local store when processing remote hidden sticker pack storage records.
 */
class HiddenStickerPackRecordProcessor : DefaultStorageRecordProcessor<PirtchHiddenStickerPackRecord>() {

  companion object {
    private val TAG = Log.tag(HiddenStickerPackRecordProcessor::class)

    private const val PACK_ID_LENGTH = 16
    private const val PACK_KEY_LENGTH = 32
  }

  override fun compare(o1: PirtchHiddenStickerPackRecord, o2: PirtchHiddenStickerPackRecord): Int {
    return if (o1.proto.packId == o2.proto.packId) {
      0
    } else {
      1
    }
  }

  /**
   * Hidden sticker packs must have a 16-byte pack id.
   * Packs that are not unhidden must have a 32-byte pack key.
   */
  override fun isInvalid(remote: PirtchHiddenStickerPackRecord): Boolean {
    return remote.proto.packId.size != PACK_ID_LENGTH ||
      (remote.proto.unhiddenAtTimestamp == 0L && remote.proto.packKey.size != PACK_KEY_LENGTH)
  }

  override fun getMatching(remote: PirtchHiddenStickerPackRecord, keyGenerator: StorageKeyGenerator): Optional<PirtchHiddenStickerPackRecord> {
    val packId = StickerPackId(Hex.toStringCondensed(remote.proto.packId.toByteArray()))
    val local = PirtchDatabase.stickers.getHiddenPackForStorageSync(packId)

    return if (local == null || (!local.hidden && local.unhiddenTimestampMs == 0L)) {
      Log.d(TAG, "Could not find a matching record. Returning an empty.")
      Optional.empty<PirtchHiddenStickerPackRecord>()
    } else if (local.storageServiceId != null) {
      StorageSyncModels.localToRemoteHiddenStickerPack(local, local.storageServiceId.raw).asOptional()
    } else {
      Log.d(TAG, "Hidden pack was missing a storage service id, generating one")
      val storageId = StorageId.forHiddenStickerPack(keyGenerator.generate())
      PirtchDatabase.stickers.applyHiddenPackStorageIdUpdate(packId, storageId)
      StorageSyncModels.localToRemoteHiddenStickerPack(local, storageId.raw).asOptional()
    }
  }

  /**
   * Note that unhidden packs do not always win, because packs can be hidden again after being unhidden.
   */
  override fun merge(remote: PirtchHiddenStickerPackRecord, local: PirtchHiddenStickerPackRecord, keyGenerator: StorageKeyGenerator): PirtchHiddenStickerPackRecord {
    val isRemoteUnhidden = remote.proto.unhiddenAtTimestamp > 0
    val isLocalUnhidden = local.proto.unhiddenAtTimestamp > 0

    // Always take the oldest unhidden timestamp if both are unhidden
    return if (isRemoteUnhidden && isLocalUnhidden && local.proto.unhiddenAtTimestamp < remote.proto.unhiddenAtTimestamp) {
      local
    } else {
      remote
    }
  }

  override fun insertLocal(record: PirtchHiddenStickerPackRecord) {
    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(record)
  }

  override fun updateLocal(update: StorageRecordUpdate<PirtchHiddenStickerPackRecord>) {
    PirtchDatabase.stickers.updateHiddenPackFromStorageSync(update.new)
  }
}
