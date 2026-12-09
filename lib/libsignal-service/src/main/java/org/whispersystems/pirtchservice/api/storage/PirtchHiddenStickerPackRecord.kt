/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api.storage

import org.whispersystems.pirtchservice.internal.storage.protos.HiddenStickerPackRecord
import java.io.IOException

/**
 * Wrapper around a [HiddenStickerPackRecord] to pair it with a [StorageId].
 */
data class PirtchHiddenStickerPackRecord(
  override val id: StorageId,
  override val proto: HiddenStickerPackRecord
) : PirtchRecord<HiddenStickerPackRecord> {

  companion object {
    fun newBuilder(serializedUnknowns: ByteArray?): HiddenStickerPackRecord.Builder {
      return serializedUnknowns?.let { builderFromUnknowns(it) } ?: HiddenStickerPackRecord.Builder()
    }

    private fun builderFromUnknowns(serializedUnknowns: ByteArray): HiddenStickerPackRecord.Builder {
      return try {
        HiddenStickerPackRecord.ADAPTER.decode(serializedUnknowns).newBuilder()
      } catch (e: IOException) {
        HiddenStickerPackRecord.Builder()
      }
    }
  }
}
