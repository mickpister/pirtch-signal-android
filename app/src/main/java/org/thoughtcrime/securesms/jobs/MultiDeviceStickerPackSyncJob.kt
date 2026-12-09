package org.thoughtcrime.securesms.jobs

import okio.ByteString.Companion.toByteString
import org.pirtch.core.util.Hex
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.StickerTables.StickerPackRecordReader
import org.thoughtcrime.securesms.jobmanager.CoroutineJob
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.jobmanager.impl.SealedSenderConstraint
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.OutgoingContent
import org.whispersystems.pirtchservice.internal.push.SyncMessage
import kotlin.time.Duration.Companion.days

/**
 * Tells linked devices about all installed sticker packs.
 */
class MultiDeviceStickerPackSyncJob(parameters: Parameters) : CoroutineJob(parameters) {

  companion object {
    private val TAG = Log.tag(MultiDeviceStickerPackSyncJob::class.java)

    const val KEY = "MultiDeviceStickerPackSyncJob"
  }

  constructor() : this(
    Parameters.Builder()
      .setQueue("MultiDeviceStickerPackSyncJob")
      .addConstraint(NetworkConstraint.KEY)
      .addConstraint(SealedSenderConstraint.KEY)
      .setLifespan(1.days.inWholeMilliseconds)
      .build()
  )

  override fun serialize(): ByteArray? = null

  override fun getFactoryKey(): String = KEY

  override suspend fun doRun(): Result {
    if (!Recipient.self().isRegistered) {
      Log.w(TAG, "Not registered, aborting...")
      return Result.failure()
    }

    if (!PirtchStore.account.isMultiDevice) {
      Log.i(TAG, "Not multi device, aborting...")
      return Result.success()
    }

    val operations = StickerPackRecordReader(PirtchDatabase.stickers.getInstalledStickerPacks()).use { reader ->
      reader.asSequence()
        .map { pack ->
          SyncMessage.StickerPackOperation(
            packId = Hex.fromStringCondensed(pack.packId).toByteString(),
            packKey = Hex.fromStringCondensed(pack.packKey).toByteString(),
            type = SyncMessage.StickerPackOperation.Type.INSTALL
          )
        }
        .toList()
    }

    val result = PirtchNetwork.messageService.sendSyncMessage(
      timestamp = System.currentTimeMillis(),
      envelopeContent = OutgoingContent.syncStickerPackOperations(operations),
      urgent = false,
      onEncrypted = null
    )

    return result.fold(
      ifRight = { Result.success() },
      ifLeft = { error -> error.toSyncJobResult(TAG, "sticker pack sync", defaultBackoff()) }
    )
  }

  override fun onFailure() {
    Log.w(TAG, "Failed to sync sticker pack operation!")
  }

  class Factory : Job.Factory<MultiDeviceStickerPackSyncJob?> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): MultiDeviceStickerPackSyncJob {
      return MultiDeviceStickerPackSyncJob(parameters)
    }
  }
}
