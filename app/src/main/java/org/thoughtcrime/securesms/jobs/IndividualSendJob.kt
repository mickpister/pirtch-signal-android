package org.thoughtcrime.securesms.jobs

import okio.utf8Size
import org.pirtch.core.util.UuidUtil.parseOrThrow
import org.pirtch.core.util.logging.Log
import org.signal.libsignal.protocol.NoSessionException
import org.thoughtcrime.securesms.crypto.SealedSenderAccessUtil
import org.thoughtcrime.securesms.database.NoSuchMessageException
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable.SealedSenderAccessMode
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.MessageRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.JsonJobData
import org.thoughtcrime.securesms.jobs.ConversationShortcutRankingUpdateJob.Companion.enqueueForOutgoingIfNecessary
import org.thoughtcrime.securesms.jobs.RetrieveProfileJob.Companion.enqueue
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.mms.MmsException
import org.thoughtcrime.securesms.mms.OutgoingMessage
import org.thoughtcrime.securesms.ratelimit.ProofRequiredExceptionHandler
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientUtil
import org.thoughtcrime.securesms.transport.RetryLaterException
import org.thoughtcrime.securesms.transport.UndeliverableMessageException
import org.thoughtcrime.securesms.util.PirtchLocalMetrics
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender.IndividualSendEvents
import org.whispersystems.pirtchservice.api.crypto.ContentHint
import org.whispersystems.pirtchservice.api.crypto.UntrustedIdentityException
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachment
import org.whispersystems.pirtchservice.api.messages.PirtchServiceDataMessage
import org.whispersystems.pirtchservice.api.messages.PirtchServiceDataMessage.PaymentActivation
import org.whispersystems.pirtchservice.api.messages.PirtchServiceEditMessage
import org.whispersystems.pirtchservice.api.messages.PirtchServiceMessageLimits
import org.whispersystems.pirtchservice.api.messages.PirtchServicePreview
import org.whispersystems.pirtchservice.api.messages.shared.SharedContact
import org.whispersystems.pirtchservice.api.push.exceptions.ProofRequiredException
import org.whispersystems.pirtchservice.api.push.exceptions.ServerRejectedException
import org.whispersystems.pirtchservice.api.push.exceptions.UnregisteredUserException
import org.whispersystems.pirtchservice.internal.push.BodyRange
import org.whispersystems.pirtchservice.internal.push.DataMessage
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Optional

class IndividualSendJob private constructor(parameters: Parameters, private val messageId: Long) : PushSendJob(parameters) {

  companion object {
    const val KEY: String = "PushMediaSendJob"

    private val TAG = Log.tag(IndividualSendJob::class.java)

    private const val KEY_MESSAGE_ID = "message_id"

    @JvmStatic
    fun getMessageId(serializedData: ByteArray?): Long {
      val data = JsonJobData.deserialize(serializedData)
      return data.getLong(KEY_MESSAGE_ID)
    }
  }

  override fun serialize(): ByteArray? {
    return JsonJobData.Builder().putLong(KEY_MESSAGE_ID, messageId).serialize()
  }

  override fun getFactoryKey(): String {
    return KEY
  }

  override fun onAdded() {
    PirtchDatabase.messages.markAsSending(messageId)
  }

  @Throws(IOException::class, MmsException::class, NoSuchMessageException::class, UndeliverableMessageException::class, RetryLaterException::class)
  public override fun onPushSend() {
    PirtchLocalMetrics.IndividualMessageSend.onJobStarted(messageId)

    val expirationManager = AppDependencies.expiringMessageManager
    val message = PirtchDatabase.messages.getOutgoingMessage(messageId)
    val threadId = PirtchDatabase.messages.getMessageRecord(messageId).threadId
    val originalEditedMessage = if (message.messageToEdit > 0) PirtchDatabase.messages.getMessageRecordOrNull(message.messageToEdit) else null

    if (PirtchDatabase.messages.isSent(messageId)) {
      warn(TAG, message.sentTimeMillis.toString(), "Message $messageId was already sent. Ignoring.")
      return
    }

    try {
      log(TAG, message.sentTimeMillis.toString(), "Sending message: $messageId, Recipient: ${message.threadRecipient.id}, Thread: $threadId, Attachments: ${buildAttachmentString(message.attachments)}, Editing: ${originalEditedMessage?.dateSent ?: "N/A"}")

      RecipientUtil.shareProfileIfFirstSecureMessage(message.threadRecipient)

      val recipient = message.threadRecipient.fresh()
      val profileKey = recipient.profileKey
      val accessMode = recipient.sealedSenderAccessMode

      val unidentified = try {
        deliver(message, originalEditedMessage)
      } catch (e: NoSessionException) {
        warn(TAG, message.sentTimeMillis.toString(), "Failed to send message, likely due to a missing or corrupt session. Archiving sessions and retrying.", e)

        val recipientId = message.threadRecipient.id
        AppDependencies.protocolStore.aci().sessions().archiveSessions(recipientId)
        AppDependencies.protocolStore.pniOrNull()?.sessions()?.archiveSessions(recipientId)

        throw RetryLaterException()
      }

      PirtchDatabase.messages.markAsSent(messageId)
      markAttachmentsUploaded(messageId, message)
      PirtchDatabase.messages.markUnidentified(messageId, unidentified)

      // For scheduled messages, which may not have updated the thread with its snippet yet
      PirtchDatabase.threads.updateSilently(threadId, false)

      if (recipient.isSelf) {
        PirtchDatabase.messages.incrementDeliveryReceiptCount(message.sentTimeMillis, recipient.id, System.currentTimeMillis())
        PirtchDatabase.messages.incrementReadReceiptCount(message.sentTimeMillis, recipient.id, System.currentTimeMillis())
        PirtchDatabase.messages.incrementViewedReceiptCount(message.sentTimeMillis, recipient.id, System.currentTimeMillis())
      }

      if (unidentified && accessMode == SealedSenderAccessMode.UNKNOWN && profileKey == null) {
        log(TAG, message.sentTimeMillis.toString(), "Marking recipient as UD-unrestricted following a UD send.")
        PirtchDatabase.recipients.setSealedSenderAccessMode(recipient.id, SealedSenderAccessMode.UNRESTRICTED)
      } else if (unidentified && accessMode == SealedSenderAccessMode.UNKNOWN) {
        log(TAG, message.sentTimeMillis.toString(), "Marking recipient as UD-enabled following a UD send.")
        PirtchDatabase.recipients.setSealedSenderAccessMode(recipient.id, SealedSenderAccessMode.ENABLED)
      } else if (!unidentified && accessMode != SealedSenderAccessMode.DISABLED) {
        log(TAG, message.sentTimeMillis.toString(), "Marking recipient as UD-disabled following a non-UD send.")
        PirtchDatabase.recipients.setSealedSenderAccessMode(recipient.id, SealedSenderAccessMode.DISABLED)
      }

      if (originalEditedMessage != null && originalEditedMessage.expireStarted > 0) {
        PirtchDatabase.messages.markExpireStarted(messageId, originalEditedMessage.expireStarted)
        expirationManager.scheduleDeletion(messageId, true, originalEditedMessage.expireStarted, originalEditedMessage.expiresIn)
      } else if (message.expiresIn > 0 && !message.isExpirationUpdate) {
        PirtchDatabase.messages.markExpireStarted(messageId)
        expirationManager.scheduleDeletion(messageId, true, message.expiresIn)
      }

      if (message.isViewOnce) {
        PirtchDatabase.attachments.deleteAttachmentFilesForViewOnceMessage(messageId)
      }

      enqueueForOutgoingIfNecessary(recipient)

      log(TAG, message.sentTimeMillis.toString(), "Sent message: $messageId")
    } catch (uue: UnregisteredUserException) {
      warn(TAG, "Failure", uue)

      PirtchDatabase.messages.markAsSentFailed(messageId)
      notifyMediaMessageDeliveryFailed(context, messageId)
      AppDependencies.jobManager.add(DirectoryRefreshJob(false))
    } catch (uie: UntrustedIdentityException) {
      warn(TAG, "Failure", uie)

      val recipient = Recipient.external(uie.identifier)
      if (recipient == null) {
        Log.w(TAG, "Failed to create a Recipient for the identifier!")
        return
      }

      PirtchDatabase.messages.addMismatchedIdentity(messageId, recipient.id, uie.getIdentityKey())
      PirtchDatabase.messages.markAsSentFailed(messageId)
      enqueue(recipient.id, true)
    } catch (e: ProofRequiredException) {
      val result = ProofRequiredExceptionHandler.handle(context, e, PirtchDatabase.threads.getRecipientForThreadId(threadId), threadId, messageId)
      if (result.isRetry()) {
        throw RetryLaterException()
      } else {
        throw e
      }
    }

    PirtchLocalMetrics.IndividualMessageSend.onJobFinished(messageId)
  }

  public override fun onRetry() {
    PirtchLocalMetrics.IndividualMessageSend.cancel(messageId)
    super.onRetry()
  }

  override fun onFailure() {
    PirtchLocalMetrics.IndividualMessageSend.cancel(messageId)
    PirtchDatabase.messages.markAsSentFailed(messageId)
    notifyMediaMessageDeliveryFailed(context, messageId)
  }

  @Throws(IOException::class, UnregisteredUserException::class, UntrustedIdentityException::class, UndeliverableMessageException::class)
  private fun deliver(message: OutgoingMessage, originalEditedMessage: MessageRecord?): Boolean {
    if (message.body.utf8Size() > PirtchServiceMessageLimits.MAX_INLINE_BODY_SIZE_BYTES) {
      throw UndeliverableMessageException("The total body size was greater than our limit of " + PirtchServiceMessageLimits.MAX_INLINE_BODY_SIZE_BYTES + " bytes.")
    }

    try {
      var messageRecipient = message.threadRecipient.fresh()

      if (messageRecipient.isUnregistered) {
        throw UndeliverableMessageException(messageRecipient.id.toString() + " not registered!")
      }

      if (!messageRecipient.hasServiceId) {
        messageRecipient = messageRecipient.fresh()

        if (!messageRecipient.hasServiceId) {
          throw UndeliverableMessageException(messageRecipient.id.toString() + " has no serviceId!")
        }
      }

      val messageSender = AppDependencies.pirtchServiceMessageSender
      val address = RecipientUtil.toPirtchServiceAddress(context, messageRecipient)
      val attachments = message.attachments.filter { !it.isSticker }
      val serviceAttachments: List<PirtchServiceAttachment> = getAttachmentPointersFor(attachments)
      val profileKey: Optional<ByteArray> = getProfileKey(messageRecipient)
      val sticker: Optional<PirtchServiceDataMessage.Sticker> = getStickerFor(message)
      val sharedContacts: List<SharedContact> = getSharedContactsFor(message)
      val previews: List<PirtchServicePreview> = getPreviewsFor(message)
      val giftBadge = getGiftBadgeFor(message)
      val payment = getPayment(message)
      val bodyRanges: List<BodyRange>? = getBodyRanges(message)
      val pollCreate = getPollCreate(message)
      val pollTerminate = getPollTerminate(message)
      val pinnedMessage = getPinnedMessage(message)
      val mediaMessageBuilder = PirtchServiceDataMessage.newBuilder()
        .withBody(message.body)
        .withAttachments(serviceAttachments)
        .withTimestamp(message.sentTimeMillis)
        .withExpiration((message.expiresIn / 1000).toInt())
        .withExpireTimerVersion(message.expireTimerVersion)
        .withViewOnce(message.isViewOnce)
        .withProfileKey(profileKey.orElse(null))
        .withSticker(sticker.orElse(null))
        .withSharedContacts(sharedContacts)
        .withPreviews(previews)
        .withGiftBadge(giftBadge)
        .asExpirationUpdate(message.isExpirationUpdate)
        .withPayment(payment)
        .withBodyRanges(bodyRanges)
        .withPollCreate(pollCreate)
        .withPollTerminate(pollTerminate)
        .withPinnedMessage(pinnedMessage)

      if (message.parentStoryId != null) {
        try {
          val storyRecord = PirtchDatabase.messages.getMessageRecord(message.parentStoryId.asMessageId().id)
          val storyRecipient = storyRecord.fromRecipient

          val storyContext = PirtchServiceDataMessage.StoryContext(storyRecipient.requireServiceId(), storyRecord.dateSent)
          mediaMessageBuilder.withStoryContext(storyContext)

          val reaction: Optional<PirtchServiceDataMessage.Reaction> = getStoryReactionFor(message, storyContext)
          if (reaction.isPresent) {
            mediaMessageBuilder.withReaction(reaction.get())
            mediaMessageBuilder.withBody(null)
          }
        } catch (e: NoSuchMessageException) {
          throw UndeliverableMessageException(e)
        }
      } else {
        mediaMessageBuilder.withQuote(getQuoteFor(message).orElse(null))
      }

      if (message.giftBadge != null || message.isPaymentsNotification) {
        mediaMessageBuilder.withBody(null)
      }

      val mediaMessage = mediaMessageBuilder.build()

      if (originalEditedMessage != null) {
        if (PirtchStore.account.aci == address.serviceId) {
          val result = messageSender.sendSelfSyncEditMessage(PirtchServiceEditMessage(originalEditedMessage.dateSent, mediaMessage))
          PirtchDatabase.messageLog.insertIfPossible(messageRecipient.id, message.sentTimeMillis, result, ContentHint.RESENDABLE, MessageId(messageId), false)

          return SealedSenderAccessUtil.getSealedSenderCertificate() != null
        } else {
          val result = messageSender.sendEditMessage(
            address,
            SealedSenderAccessUtil.getSealedSenderAccessFor(messageRecipient),
            ContentHint.RESENDABLE,
            mediaMessage,
            IndividualSendEvents.EMPTY,
            message.isUrgent,
            originalEditedMessage.dateSent
          )
          PirtchDatabase.messageLog.insertIfPossible(messageRecipient.id, message.sentTimeMillis, result, ContentHint.RESENDABLE, MessageId(messageId), false)

          return result.success.isUnidentified
        }
      } else if (PirtchStore.account.aci == address.serviceId) {
        val result = messageSender.sendSyncMessage(mediaMessage)
        PirtchDatabase.messageLog.insertIfPossible(messageRecipient.id, message.sentTimeMillis, result, ContentHint.RESENDABLE, MessageId(messageId), false)
        return SealedSenderAccessUtil.getSealedSenderCertificate() != null
      } else {
        PirtchLocalMetrics.IndividualMessageSend.onDeliveryStarted(messageId, message.sentTimeMillis)
        val result = messageSender.sendDataMessage(
          address,
          SealedSenderAccessUtil.getSealedSenderAccessFor(messageRecipient),
          ContentHint.RESENDABLE,
          mediaMessage,
          MetricEventListener(messageId),
          message.isUrgent,
          messageRecipient.needsPniSignature
        )

        PirtchDatabase.messageLog.insertIfPossible(messageRecipient.id, message.sentTimeMillis, result, ContentHint.RESENDABLE, MessageId(messageId), message.isUrgent)

        if (messageRecipient.needsPniSignature) {
          PirtchDatabase.pendingPniSignatureMessages.insertIfNecessary(messageRecipient.id, message.sentTimeMillis, result)
        }

        return result.success.isUnidentified
      }
    } catch (e: FileNotFoundException) {
      warn(TAG, message.sentTimeMillis.toString(), e)
      throw UndeliverableMessageException(e)
    } catch (e: ServerRejectedException) {
      throw UndeliverableMessageException(e)
    }
  }

  private fun getPayment(message: OutgoingMessage): PirtchServiceDataMessage.Payment? {
    if (message.isPaymentsNotification) {
      val paymentUuid = parseOrThrow(message.body)
      val payment = PirtchDatabase.payments.getPayment(paymentUuid)

      if (payment == null) {
        Log.w(TAG, "Could not find payment, cannot send notification $paymentUuid")
        return null
      }

      if (payment.receipt == null) {
        Log.w(TAG, "Could not find payment receipt, cannot send notification $paymentUuid")
        return null
      }

      return PirtchServiceDataMessage.Payment(PirtchServiceDataMessage.PaymentNotification(payment.receipt!!, payment.note), null)
    } else {
      var type: DataMessage.Payment.Activation.Type? = null

      if (message.isRequestToActivatePayments) {
        type = DataMessage.Payment.Activation.Type.REQUEST
      } else if (message.isPaymentsActivated) {
        type = DataMessage.Payment.Activation.Type.ACTIVATED
      }

      return if (type != null) {
        PirtchServiceDataMessage.Payment(null, PaymentActivation(type))
      } else {
        null
      }
    }
  }

  private class MetricEventListener(private val messageId: Long) : IndividualSendEvents {
    override fun onMessageEncrypted() {
      PirtchLocalMetrics.IndividualMessageSend.onMessageEncrypted(messageId)
    }

    override fun onMessageSent() {
      PirtchLocalMetrics.IndividualMessageSend.onMessageSent(messageId)
    }

    override fun onSyncMessageEncrypted() {
      PirtchLocalMetrics.IndividualMessageSend.onSyncMessageEncrypted(messageId)
    }

    override fun onSyncMessageSent() {
      PirtchLocalMetrics.IndividualMessageSend.onSyncMessageSent(messageId)
    }
  }

  class Factory : Job.Factory<IndividualSendJob?> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): IndividualSendJob {
      val data = JsonJobData.deserialize(serializedData)
      return IndividualSendJob(parameters, data.getLong(KEY_MESSAGE_ID))
    }
  }
}
