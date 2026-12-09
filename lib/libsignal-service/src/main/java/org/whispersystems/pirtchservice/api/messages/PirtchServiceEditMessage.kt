package org.whispersystems.pirtchservice.api.messages

data class PirtchServiceEditMessage(
  val targetSentTimestamp: Long,
  val dataMessage: PirtchServiceDataMessage
)
