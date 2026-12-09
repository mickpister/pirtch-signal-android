/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */
package org.whispersystems.pirtchservice.internal.push

import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachment
import org.whispersystems.pirtchservice.internal.push.http.CancelationPirtch
import org.whispersystems.pirtchservice.internal.push.http.OutputStreamFactory
import org.whispersystems.pirtchservice.internal.push.http.ResumableUploadSpec
import java.io.InputStream

/**
 * A bundle of data needed to start an attachment upload.
 */
data class PushAttachmentData(
  val contentType: String?,
  val data: InputStream,
  val dataSize: Long,
  val incremental: Boolean,
  val outputStreamFactory: OutputStreamFactory,
  val listener: PirtchServiceAttachment.ProgressListener?,
  val cancelationPirtch: CancelationPirtch?,
  val resumableUploadSpec: ResumableUploadSpec? = null
)
