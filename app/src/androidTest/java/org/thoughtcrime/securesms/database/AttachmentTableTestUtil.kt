/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import org.pirtch.core.models.database.AttachmentId
import org.pirtch.core.util.Base64
import org.pirtch.core.util.Util
import org.pirtch.network.api.AttachmentUploadResult
import org.thoughtcrime.securesms.attachments.Cdn
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachmentRemoteId
import kotlin.random.Random

object AttachmentTableTestUtil {

  fun createUploadResult(attachmentId: AttachmentId, uploadTimestamp: Long = System.currentTimeMillis(), blurHash: String? = null): AttachmentUploadResult {
    val databaseAttachment = PirtchDatabase.attachments.getAttachment(attachmentId)!!

    return AttachmentUploadResult(
      remoteId = PirtchServiceAttachmentRemoteId.V4("somewhere-${Random.nextLong()}"),
      cdnNumber = Cdn.CDN_3.cdnNumber,
      key = databaseAttachment.remoteKey?.let { Base64.decode(it) } ?: Util.getSecretBytes(64),
      digest = Random.nextBytes(32),
      incrementalDigest = Random.nextBytes(16),
      incrementalDigestChunkSize = 5,
      uploadTimestamp = uploadTimestamp,
      dataSize = databaseAttachment.size,
      blurHash = blurHash ?: databaseAttachment.blurHash?.hash,
      audioHash = databaseAttachment.audioHash?.hash
    )
  }
}
