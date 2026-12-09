package org.whispersystems.pirtchservice.api.crypto

import org.whispersystems.pirtchservice.internal.push.Content

/**
 * Represents the output of decrypting a [PirtchServiceProtos.Envelope] via [PirtchServiceCipher.decrypt]
 *
 * @param content The [PirtchServiceProtos.Content] that was decrypted from the envelope.
 * @param metadata The decrypted metadata of the envelope. Represents sender information that may have
 *                 been encrypted with sealed sender.
 */
data class PirtchServiceCipherResult(
  val content: Content,
  val metadata: EnvelopeMetadata
)
