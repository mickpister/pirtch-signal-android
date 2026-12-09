package org.whispersystems.pirtchservice.api.storage

import org.whispersystems.pirtchservice.internal.storage.protos.ContactRecord
import java.io.IOException

/**
 * Wrapper around a [ContactRecord] to pair it with a [StorageId].
 */
data class PirtchContactRecord(
  override val id: StorageId,
  override val proto: ContactRecord
) : PirtchRecord<ContactRecord> {

  companion object {
    fun newBuilder(serializedUnknowns: ByteArray?): ContactRecord.Builder {
      return serializedUnknowns?.let { builderFromUnknowns(it) } ?: ContactRecord.Builder()
    }

    private fun builderFromUnknowns(serializedUnknowns: ByteArray): ContactRecord.Builder {
      return try {
        ContactRecord.ADAPTER.decode(serializedUnknowns).newBuilder()
      } catch (e: IOException) {
        ContactRecord.Builder()
      }
    }
  }
}
