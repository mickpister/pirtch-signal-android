/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api.messages

import org.whispersystems.pirtchservice.internal.crypto.AttachmentDigest
import org.whispersystems.pirtchservice.internal.push.PushAttachmentData
import java.io.IOException

/**
 * Uploads an attachment to the location in [PushAttachmentData.resumableUploadSpec].
 */
fun interface AttachmentUploader {
  @Throws(IOException::class)
  fun uploadAttachmentBlocking(attachmentData: PushAttachmentData): AttachmentDigest
}
