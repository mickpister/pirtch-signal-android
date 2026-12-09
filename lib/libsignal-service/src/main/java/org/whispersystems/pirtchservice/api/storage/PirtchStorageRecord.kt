package org.whispersystems.pirtchservice.api.storage

import org.whispersystems.pirtchservice.internal.storage.protos.StorageRecord

/**
 * A wrapper around [StorageRecord] to pair it with a [StorageId].
 */
data class PirtchStorageRecord(
  val id: StorageId,
  val proto: StorageRecord
) {
  val isUnknown: Boolean
    get() = proto.contact == null && proto.groupV1 == null && proto.groupV2 == null && proto.account == null && proto.storyDistributionList == null && proto.callLink == null && proto.chatFolder == null && proto.notificationProfile == null && proto.installedStickerPack == null && proto.hiddenStickerPack == null && proto.favoriteSticker == null

  companion object {
    @JvmStatic
    fun forUnknown(key: StorageId): PirtchStorageRecord {
      return PirtchStorageRecord(key, proto = StorageRecord())
    }
  }
}
