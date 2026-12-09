package org.thoughtcrime.securesms.messages

import org.whispersystems.pirtchservice.api.crypto.EnvelopeMetadata
import org.whispersystems.pirtchservice.internal.push.Content
import org.whispersystems.pirtchservice.internal.push.Envelope

data class TestMessage(
  val envelope: Envelope,
  val content: Content,
  val metadata: EnvelopeMetadata,
  val serverDeliveredTimestamp: Long
)
