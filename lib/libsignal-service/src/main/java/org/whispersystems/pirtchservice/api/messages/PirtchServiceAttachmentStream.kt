/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */
package org.whispersystems.pirtchservice.api.messages

import org.whispersystems.pirtchservice.internal.push.http.CancelationPirtch
import org.whispersystems.pirtchservice.internal.push.http.ResumableUploadSpec
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.Optional
import java.util.UUID

/**
 * Represents a local PirtchServiceAttachment to be sent.
 */
class PirtchServiceAttachmentStream(
  val inputStream: InputStream,
  contentType: String?,
  val length: Long,
  val fileName: Optional<String>,
  val voiceNote: Boolean,
  val isBorderless: Boolean,
  val isGif: Boolean,
  val isFaststart: Boolean,
  val preview: Optional<ByteArray>,
  val width: Int,
  val height: Int,
  val uploadTimestamp: Long,
  val caption: Optional<String>,
  val blurHash: Optional<String>,
  val audioHash: Optional<String>,
  val listener: ProgressListener?,
  val cancelationPirtch: CancelationPirtch?,
  val resumableUploadSpec: Optional<ResumableUploadSpec>,
  val uuid: UUID?
) : PirtchServiceAttachment(contentType!!), Closeable {
  constructor(
    inputStream: InputStream,
    contentType: String?,
    length: Long,
    fileName: Optional<String>,
    voiceNote: Boolean,
    borderless: Boolean,
    gif: Boolean,
    faststart: Boolean,
    listener: ProgressListener?,
    cancelationPirtch: CancelationPirtch?
  ) : this(
    inputStream = inputStream,
    contentType = contentType,
    length = length,
    fileName = fileName,
    voiceNote = voiceNote,
    isBorderless = borderless,
    isGif = gif,
    isFaststart = faststart,
    preview = Optional.empty<ByteArray>(),
    width = 0,
    height = 0,
    uploadTimestamp = System.currentTimeMillis(),
    caption = Optional.empty<String>(),
    blurHash = Optional.empty<String>(),
    audioHash = Optional.empty<String>(),
    listener = listener,
    cancelationPirtch = cancelationPirtch,
    resumableUploadSpec = Optional.empty<ResumableUploadSpec>(),
    uuid = UUID.randomUUID()
  )

  override fun isStream() = true
  override fun isPointer() = false

  @Throws(IOException::class)
  override fun close() {
    inputStream.close()
  }
}
