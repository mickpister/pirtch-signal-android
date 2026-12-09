package org.thoughtcrime.securesms.database.model

import org.pirtch.core.models.recipients.RecipientId
import org.whispersystems.pirtchservice.api.crypto.ContentHint
import org.whispersystems.pirtchservice.internal.push.Content

/**
 * Model class for reading from the [org.thoughtcrime.securesms.database.MessageSendLogTables].
 */
data class MessageLogEntry(
  val recipientId: RecipientId,
  val dateSent: Long,
  val content: Content,
  val contentHint: ContentHint,
  @get:JvmName("isUrgent")
  val urgent: Boolean,
  val relatedMessages: List<MessageId>
) {
  val hasRelatedMessage: Boolean
    @JvmName("hasRelatedMessage")
    get() = relatedMessages.isNotEmpty()
}
