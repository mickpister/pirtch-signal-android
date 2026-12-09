/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.archive.stream

import org.pirtch.archive.proto.BackupInfo
import org.pirtch.archive.proto.Frame
import org.pirtch.core.util.toJson
import java.io.IOException
import java.io.OutputStream

/**
 * Writes backup frames to the wrapped stream as newline-delimited JSON (JSONL).
 */
class JsonBackupWriter(private val outputStream: OutputStream) : BackupExportWriter {

  @Throws(IOException::class)
  override fun write(header: BackupInfo) {
    outputStream.write((header.toJson() + "\n").toByteArray())
  }

  @Throws(IOException::class)
  override fun write(frame: Frame) {
    outputStream.write((frame.toJson() + "\n").toByteArray())
  }

  override fun close() {
    outputStream.close()
  }
}
