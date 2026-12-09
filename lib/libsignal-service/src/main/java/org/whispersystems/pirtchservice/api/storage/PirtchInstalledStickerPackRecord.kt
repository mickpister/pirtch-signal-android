package org.whispersystems.pirtchservice.api.storage

import org.whispersystems.pirtchservice.internal.storage.protos.InstalledStickerPackRecord
import java.io.IOException

/**
 * Wrapper around a [InstalledStickerPackRecord] to pair it with a [StorageId].
 */
data class PirtchInstalledStickerPackRecord(
  override val id: StorageId,
  override val proto: InstalledStickerPackRecord
) : PirtchRecord<InstalledStickerPackRecord> {

  companion object {
    fun newBuilder(serializedUnknowns: ByteArray?): InstalledStickerPackRecord.Builder {
      return serializedUnknowns?.let { builderFromUnknowns(it) } ?: InstalledStickerPackRecord.Builder()
    }

    private fun builderFromUnknowns(serializedUnknowns: ByteArray): InstalledStickerPackRecord.Builder {
      return try {
        InstalledStickerPackRecord.ADAPTER.decode(serializedUnknowns).newBuilder()
      } catch (e: IOException) {
        InstalledStickerPackRecord.Builder()
      }
    }
  }
}
