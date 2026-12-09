/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.processor

import okio.ByteString.Companion.toByteString
import org.pirtch.archive.proto.Frame
import org.pirtch.archive.proto.StickerPack
import org.pirtch.archive.stream.BackupFrameEmitter
import org.pirtch.core.util.Hex
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.backup.v2.ExportSkips
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.StickerTables.StickerPackRecordReader
import org.thoughtcrime.securesms.database.model.StickerPackRecord
import java.io.IOException

private val TAG = Log.tag(InstalledStickerPackArchiveProcessor::class)

/**
 * Handles importing/exporting installed [StickerPack] frames for an archive. For hidden packs, see [HiddenStickerPackArchiveProcessor].
 */
object InstalledStickerPackArchiveProcessor {
  fun export(db: PirtchDatabase, emitter: BackupFrameEmitter) {
    StickerPackRecordReader(db.stickerTables.getAllStickerPacks()).use { reader ->
      var record: StickerPackRecord? = null
      while (reader.getNext()?.let { record = it } != null) {
        if (record!!.isInstalled) {
          val frame = record!!.toBackupFrame() ?: continue
          emitter.emit(frame)
        }
      }
    }
  }

  fun import(stickerPack: StickerPack) {
    PirtchDatabase.stickers.insertPackReference(
      packId = Hex.toStringCondensed(stickerPack.packId.toByteArray()),
      packKey = Hex.toStringCondensed(stickerPack.packKey.toByteArray())
    )
  }
}

private fun StickerPackRecord.toBackupFrame(): Frame? {
  val packIdBytes = try {
    Hex.fromStringCondensed(this.packId)?.takeIf { it.size == 16 } ?: throw IOException("Incorrect length!")
  } catch (e: IOException) {
    Log.w(TAG, ExportSkips.invalidStickerPackId())
    return null
  }

  val packKeyBytes = try {
    Hex.fromStringCondensed(this.packKey)?.takeIf { it.size == 32 } ?: throw IOException("Incorrect length!")
  } catch (e: IOException) {
    Log.w(TAG, ExportSkips.invalidStickerPackKey())
    return null
  }

  val pack = StickerPack(
    packId = packIdBytes.toByteString(),
    packKey = packKeyBytes.toByteString()
  )
  return Frame(installedStickerPack = pack)
}
