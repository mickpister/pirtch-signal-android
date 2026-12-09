/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.jobs

import okio.ByteString.Companion.toByteString
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.orNull
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.jobmanager.CoroutineJob
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.jobmanager.impl.SealedSenderConstraint
import org.thoughtcrime.securesms.jobs.protos.MultiDeviceAttachmentBackfillRequestJobData
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.OutgoingContent
import org.whispersystems.pirtchservice.internal.push.AddressableMessage
import org.whispersystems.pirtchservice.internal.push.ConversationIdentifier
import org.whispersystems.pirtchservice.internal.push.SyncMessage
import kotlin.time.Duration.Companion.seconds

/**
 * Sent by a linked device to request the primary to re-upload attachments when we fail
 * to restore them automatically but the user has specifically requested we retry.
 */
class MultiDeviceAttachmentBackfillRequestJob private constructor(
  parameters: Parameters,
  private val messageId: Long
) : CoroutineJob(parameters) {

  companion object {
    private val TAG = Log.tag(MultiDeviceAttachmentBackfillRequestJob::class)

    const val KEY = "MultiDeviceAttachmentBackfillRequestJob"
  }

  constructor(messageId: Long) : this(
    Parameters.Builder()
      .setLifespan(30.seconds.inWholeMilliseconds)
      .setMaxAttempts(3)
      .addConstraint(NetworkConstraint.KEY)
      .addConstraint(SealedSenderConstraint.KEY)
      .build(),
    messageId
  )

  override fun getFactoryKey(): String = KEY

  override fun serialize(): ByteArray {
    return MultiDeviceAttachmentBackfillRequestJobData(messageId = messageId).encode()
  }

  override suspend fun doRun(): Result {
    if (PirtchStore.account.isPrimaryDevice) {
      Log.w(TAG, "Primary device should never request attachment backfill. Dropping.")
      return Result.failure()
    }

    val record = PirtchDatabase.messages.getMessageRecordOrNull(messageId)
    if (record == null) {
      Log.w(TAG, "[$messageId] No message record; cannot build backfill request.")
      return Result.failure()
    }

    val author = record.fromRecipient
    val authorServiceId = author.aci.orNull()?.toByteString()
    if (authorServiceId == null) {
      Log.w(TAG, "[$messageId] No serviceId for author ${author.id}; cannot build backfill request.")
      return Result.failure()
    }

    val threadRecipient = PirtchDatabase.threads.getRecipientForThreadId(record.threadId)
    if (threadRecipient == null) {
      Log.w(TAG, "[$messageId] No thread recipient for thread ${record.threadId}; cannot build backfill request.")
      return Result.failure()
    }

    val conversation = threadRecipient.toBackfillConversationId()
    if (conversation == null) {
      Log.w(TAG, "[$messageId] No conversation identifier for recipient ${threadRecipient.id}; cannot build backfill request.")
      return Result.failure()
    }

    val request = SyncMessage.AttachmentBackfillRequest(
      targetMessage = AddressableMessage(
        authorServiceIdBinary = authorServiceId,
        sentTimestamp = record.dateSent
      ),
      targetConversation = conversation
    )

    val result = PirtchNetwork.messageService.sendSyncMessage(
      timestamp = System.currentTimeMillis(),
      envelopeContent = OutgoingContent.syncAttachmentBackfillRequest(request),
      urgent = true,
      onEncrypted = null
    )

    return result.fold(
      ifRight = {
        Log.i(TAG, "[${record.dateSent}] Sent attachment backfill request.")
        Result.success()
      },
      ifLeft = { error ->
        error.toSyncJobResult(TAG, "attachment backfill request", defaultBackoff())
      }
    )
  }

  override fun onFailure() = Unit

  private fun Recipient.toBackfillConversationId(): ConversationIdentifier? {
    return when {
      this.isGroup -> ConversationIdentifier(threadGroupId = this.requireGroupId().decodedId.toByteString())
      this.hasAci -> ConversationIdentifier(threadServiceIdBinary = this.requireAci().toByteString())
      this.hasPni -> ConversationIdentifier(threadServiceIdBinary = this.requirePni().toByteString())
      this.hasE164 -> ConversationIdentifier(threadE164 = this.requireE164())
      else -> null
    }
  }

  class Factory : Job.Factory<MultiDeviceAttachmentBackfillRequestJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): MultiDeviceAttachmentBackfillRequestJob {
      val data = MultiDeviceAttachmentBackfillRequestJobData.ADAPTER.decode(serializedData!!)
      return MultiDeviceAttachmentBackfillRequestJob(parameters, data.messageId)
    }
  }
}
