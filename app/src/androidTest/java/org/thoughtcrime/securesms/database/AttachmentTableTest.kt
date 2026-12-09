package org.thoughtcrime.securesms.database

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.FlakyTest
import androidx.test.platform.app.InstrumentationRegistry
import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEmpty
import assertk.assertions.isNotEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import okio.ByteString.Companion.toByteString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.database.update
import org.pirtch.core.models.backup.MediaName
import org.pirtch.core.models.database.AttachmentId
import org.pirtch.core.models.media.SentMediaQuality
import org.pirtch.core.models.media.TransformProperties
import org.pirtch.core.util.Base64
import org.pirtch.core.util.Base64.decodeBase64OrThrow
import org.pirtch.core.util.copyTo
import org.pirtch.core.util.stream.NullOutputStream
import org.thoughtcrime.securesms.attachments.ArchivedAttachment
import org.thoughtcrime.securesms.attachments.Attachment
import org.thoughtcrime.securesms.attachments.PointerAttachment
import org.thoughtcrime.securesms.attachments.UriAttachment
import org.thoughtcrime.securesms.backup.v2.ArchivedMediaObject
import org.thoughtcrime.securesms.database.model.databaseprotos.AudioWaveFormData
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.mms.IncomingMessage
import org.thoughtcrime.securesms.mms.MediaStream
import org.thoughtcrime.securesms.testing.PirtchActivityRule
import org.thoughtcrime.securesms.util.MediaUtil
import org.whispersystems.pirtchservice.api.crypto.AttachmentCipherOutputStream
import org.whispersystems.pirtchservice.api.crypto.NoCipherOutputStream
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachmentPointer
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachmentRemoteId
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Optional
import java.util.UUID
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@RunWith(AndroidJUnit4::class)
class AttachmentTableTest {

  companion object {
    private const val TEST_PAGE_SIZE = 3
  }

  @get:Rule
  val harness = PirtchActivityRule(othersCount = 10)

  @Before
  fun setUp() {
    PirtchDatabase.attachments.deleteAllAttachments()
  }

  @Test
  fun givenABlob_whenIInsert2AttachmentsForPreUpload_thenIExpectDistinctIdsButSameFileName() {
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val highQualityProperties = createHighQualityTransformProperties()
    val highQualityImage = createAttachment(1, blob, highQualityProperties)
    val attachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityImage)
    val attachment2 = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityImage)

    assertNotEquals(attachment2.attachmentId, attachment.attachmentId)
    assertEquals(attachment2.fileName, attachment.fileName)
  }

  @FlakyTest
  @Test
  fun givenABlobAndDifferentTransformQuality_whenIInsert2AttachmentsForPreUpload_thenIExpectDifferentFileInfos() {
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val highQualityProperties = createHighQualityTransformProperties()
    val highQualityImage = createAttachment(1, blob, highQualityProperties)
    val lowQualityImage = createAttachment(1, blob, TransformProperties.empty())
    val attachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityImage)
    val attachment2 = PirtchDatabase.attachments.insertAttachmentForPreUpload(lowQualityImage)

    PirtchDatabase.attachments.updateAttachmentData(
      attachment,
      createMediaStream(byteArrayOf(1, 2, 3, 4, 5))
    )

    PirtchDatabase.attachments.updateAttachmentData(
      attachment2,
      createMediaStream(byteArrayOf(1, 2, 3))
    )

    val attachment1Info = PirtchDatabase.attachments.getDataFileInfo(attachment.attachmentId)
    val attachment2Info = PirtchDatabase.attachments.getDataFileInfo(attachment2.attachmentId)

    assertNotEquals(attachment1Info, attachment2Info)
  }

  @FlakyTest
  @Ignore("test is flaky")
  @Test
  fun givenIdenticalAttachmentsInsertedForPreUpload_whenIUpdateAttachmentDataAndSpecifyOnlyModifyThisAttachment_thenIExpectDifferentFileInfos() {
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val highQualityProperties = createHighQualityTransformProperties()
    val highQualityImage = createAttachment(1, blob, highQualityProperties)
    val attachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityImage)
    val attachment2 = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityImage)

    PirtchDatabase.attachments.updateAttachmentData(
      attachment,
      createMediaStream(byteArrayOf(1, 2, 3, 4, 5))
    )

    PirtchDatabase.attachments.updateAttachmentData(
      attachment2,
      createMediaStream(byteArrayOf(1, 2, 3, 4))
    )

    val attachment1Info = PirtchDatabase.attachments.getDataFileInfo(attachment.attachmentId)
    val attachment2Info = PirtchDatabase.attachments.getDataFileInfo(attachment2.attachmentId)

    assertNotEquals(attachment1Info, attachment2Info)
  }

  /**
   * Given: A previous attachment and two pre-upload attachments with the same data but different transform properties (standard and high).
   *
   * When changing content of standard pre-upload attachment to match pre-existing attachment
   *
   * Then update standard pre-upload attachment to match previous attachment, do not update high pre-upload attachment, and do
   * not delete shared pre-upload uri from disk as it is still being used by the high pre-upload attachment.
   */
  @Test
  fun doNotDeleteDedupedFileIfUsedByAnotherAttachmentWithADifferentTransformProperties() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val compressedData = byteArrayOf(1, 2, 3)

    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()

    val previousAttachment = createAttachment(1, AppDependencies.blobs.forData(compressedData).createForSingleSessionInMemory(), TransformProperties.empty())
    val previousDatabaseAttachmentId: AttachmentId = PirtchDatabase.attachments.insertAttachmentsForMessage(1, listOf(previousAttachment), emptyList()).values.first()

    val standardQualityPreUpload = createAttachment(1, blobUncompressed, TransformProperties.empty())
    val standardDatabaseAttachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(standardQualityPreUpload)

    val highQualityPreUpload = createAttachment(1, blobUncompressed, transformPropertiesForSentMediaQuality(Optional.empty(), SentMediaQuality.HIGH))
    val highDatabaseAttachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityPreUpload)

    // WHEN
    PirtchDatabase.attachments.updateAttachmentData(standardDatabaseAttachment, createMediaStream(compressedData))

    // THEN
    val previousInfo = PirtchDatabase.attachments.getDataFileInfo(previousDatabaseAttachmentId)!!
    val standardInfo = PirtchDatabase.attachments.getDataFileInfo(standardDatabaseAttachment.attachmentId)!!
    val highInfo = PirtchDatabase.attachments.getDataFileInfo(highDatabaseAttachment.attachmentId)!!

    assertNotEquals(standardInfo, highInfo)
    assertThat(highInfo.file).isNotEqualTo(standardInfo.file)
    assertThat(highInfo.file.exists()).isEqualTo(true)
  }

  /**
   * Given: Three pre-upload attachments with the same data but different transform properties (1x standard and 2x high).
   *
   * When inserting content of high pre-upload attachment.
   *
   * Then do not deduplicate with standard pre-upload attachment, but do deduplicate second high insert.
   */
  @Test
  fun doNotDedupedFileIfUsedByAnotherAttachmentWithADifferentTransformProperties() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()

    val standardQualityPreUpload = createAttachment(1, blobUncompressed, TransformProperties.empty())
    val standardDatabaseAttachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(standardQualityPreUpload)

    // WHEN
    val highQualityPreUpload = createAttachment(1, blobUncompressed, transformPropertiesForSentMediaQuality(Optional.empty(), SentMediaQuality.HIGH))
    val highDatabaseAttachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(highQualityPreUpload)

    val secondHighQualityPreUpload = createAttachment(1, blobUncompressed, transformPropertiesForSentMediaQuality(Optional.empty(), SentMediaQuality.HIGH))
    val secondHighDatabaseAttachment = PirtchDatabase.attachments.insertAttachmentForPreUpload(secondHighQualityPreUpload)

    // THEN
    val standardInfo = PirtchDatabase.attachments.getDataFileInfo(standardDatabaseAttachment.attachmentId)!!
    val highInfo = PirtchDatabase.attachments.getDataFileInfo(highDatabaseAttachment.attachmentId)!!
    val secondHighInfo = PirtchDatabase.attachments.getDataFileInfo(secondHighDatabaseAttachment.attachmentId)!!

    assertThat(highInfo.file).isNotEqualTo(standardInfo.file)
    assertThat(secondHighInfo.file).isEqualTo(highInfo.file)
    assertThat(standardInfo.file.exists()).isEqualTo(true)
    assertThat(highInfo.file.exists()).isEqualTo(true)
  }

  @Test
  fun finalizeAttachmentAfterUpload_preservesAudioWaveForm() {
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blob, TransformProperties.empty(), contentType = MediaUtil.AUDIO_AAC)
    val attachmentId = PirtchDatabase.attachments.insertAttachmentsForMessage(-1L, listOf(attachment), emptyList()).values.first()

    PirtchDatabase.attachments.writeAudioHash(attachmentId, AudioWaveFormData(durationUs = 5_000_000, waveForm = byteArrayOf(1, 2, 3).toByteString()))

    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(attachmentId, AttachmentTableTestUtil.createUploadResult(attachmentId))

    val audioHash = PirtchDatabase.attachments.getAttachment(attachmentId)!!.audioHash
    assertThat(audioHash).isNotNull()
    assertThat(audioHash!!.waveFormBytes!!.toList()).isEqualTo(listOf<Byte>(1, 2, 3))
  }

  @Test
  fun finalizeAttachmentAfterUpload_writesBlurHashWhenPresent() {
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blob, TransformProperties.empty())
    val attachmentId = PirtchDatabase.attachments.insertAttachmentsForMessage(-1L, listOf(attachment), emptyList()).values.first()

    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(attachmentId, AttachmentTableTestUtil.createUploadResult(attachmentId, blurHash = "LEHV6nWB2yk8pyo0adR*"))

    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.blurHash!!.hash).isEqualTo("LEHV6nWB2yk8pyo0adR*")
  }

  @Test
  fun resetArchiveTransferStateByPlaintextHashAndRemoteKey_singleMatch() {
    // Given an attachment with some plaintextHash+remoteKey
    val blob = AppDependencies.blobs.forData(byteArrayOf(1, 2, 3, 4, 5)).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blob, TransformProperties.empty())
    val attachmentId = PirtchDatabase.attachments.insertAttachmentsForMessage(-1L, listOf(attachment), emptyList()).values.first()
    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(attachmentId, AttachmentTableTestUtil.createUploadResult(attachmentId))
    PirtchDatabase.attachments.setArchiveTransferState(attachmentId, AttachmentTable.ArchiveTransferState.FINISHED)

    // Reset the transfer state by plaintextHash+remoteKey
    val inserted = PirtchDatabase.attachments.getAttachment(attachmentId)!!
    PirtchDatabase.attachments.resetArchiveTransferStateByPlaintextHashAndRemoteKeyIfNecessary(
      listOf(AttachmentTable.MediaNameParts(plaintextHash = inserted.dataHash!!, remoteKey = inserted.remoteKey!!))
    )

    // Verify it's been reset
    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
  }

  @Test
  fun resetArchiveTransferStateByPlaintextHashAndRemoteKey_batchedMatch() {
    // Given two archive-finished attachments that still have their local data
    val attachmentIds = listOf(byteArrayOf(1, 2, 3, 4, 5), byteArrayOf(6, 7, 8, 9, 10)).mapIndexed { index, data ->
      val blob = AppDependencies.blobs.forData(data).createForSingleSessionInMemory()
      val attachment = createAttachment(index + 1L, blob, TransformProperties.empty())
      val attachmentId = PirtchDatabase.attachments.insertAttachmentsForMessage(-1L, listOf(attachment), emptyList()).values.first()
      PirtchDatabase.attachments.finalizeAttachmentAfterUpload(attachmentId, AttachmentTableTestUtil.createUploadResult(attachmentId))
      PirtchDatabase.attachments.setArchiveTransferState(attachmentId, AttachmentTable.ArchiveTransferState.FINISHED)
      attachmentId
    }

    val mediaNames = attachmentIds.map { attachmentId ->
      val attachment = PirtchDatabase.attachments.getAttachment(attachmentId)!!
      AttachmentTable.MediaNameParts(plaintextHash = attachment.dataHash!!, remoteKey = attachment.remoteKey!!)
    }

    val results = PirtchDatabase.attachments.resetArchiveTransferStateByPlaintextHashAndRemoteKeyIfNecessary(mediaNames)

    // Both are reported as reset, and both actually are
    assertThat(results).containsExactly(AttachmentTable.ArchiveTransferStateResetResult.RESET, AttachmentTable.ArchiveTransferStateResetResult.RESET)
    attachmentIds.forEach { attachmentId ->
      assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    }
  }

  @Test
  fun resetArchiveTransferStateForLocalBackupMedia_onlyResetsLocalBackupMedia() {
    // Given one archive-finished attachment restored from a local backup, and one that wasn't
    val localBackupMessageId = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = createArchivedAttachment(localBackupKey = Random.nextBytes(32)))).map { it.messageId }.get()
    val localBackupAttachmentId = PirtchDatabase.attachments.getAttachmentsForMessage(localBackupMessageId).first().attachmentId

    val nonLocalBackupMessageId = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 1.days, attachment = createArchivedAttachment())).map { it.messageId }.get()
    val nonLocalBackupAttachmentId = PirtchDatabase.attachments.getAttachmentsForMessage(nonLocalBackupMessageId).first().attachmentId

    PirtchDatabase.attachments.setArchiveTransferState(localBackupAttachmentId, AttachmentTable.ArchiveTransferState.FINISHED)
    PirtchDatabase.attachments.setArchiveTransferState(nonLocalBackupAttachmentId, AttachmentTable.ArchiveTransferState.FINISHED)

    val resetCount = PirtchDatabase.attachments.resetArchiveTransferStateForLocalBackupMedia()

    // Only the local-backup attachment is reset
    assertThat(resetCount).isEqualTo(1)
    assertThat(PirtchDatabase.attachments.getAttachment(localBackupAttachmentId)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(PirtchDatabase.attachments.getAttachment(nonLocalBackupAttachmentId)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
  }

  @Test
  fun given10NewerAnd10OlderAttachments_whenIGetEachBatch_thenIExpectProperBucketing() {
    val now = System.currentTimeMillis().milliseconds
    val attachments = (0 until 20).map {
      createArchivedAttachment()
    }

    val newMessages = attachments.take(10).mapIndexed { index, attachment ->
      createIncomingMessage(serverTime = now - index.seconds, attachment = attachment)
    }

    val twoMonthsAgo = now - 60.days
    val oldMessages = attachments.drop(10).mapIndexed { index, attachment ->
      createIncomingMessage(serverTime = twoMonthsAgo - index.seconds, attachment = attachment)
    }

    (newMessages + oldMessages).forEach {
      PirtchDatabase.messages.insertMessageInbox(it)
    }

    val firstAttachmentsToDownload = PirtchDatabase.attachments.getLast30DaysOfRestorableAttachments(500)
    val nextAttachmentsToDownload = PirtchDatabase.attachments.getOlderRestorableAttachments(500)

    assertThat(firstAttachmentsToDownload).hasSize(10)
    val resultNewMessages = PirtchDatabase.messages.getMessages(firstAttachmentsToDownload.map { it.mmsId })
    resultNewMessages.forEach {
      assertThat(it.serverTimestamp.milliseconds >= now - 30.days).isTrue()
    }

    assertThat(nextAttachmentsToDownload).hasSize(10)
    val resultOldMessages = PirtchDatabase.messages.getMessages(nextAttachmentsToDownload.map { it.mmsId })
    resultOldMessages.forEach {
      assertThat(it.serverTimestamp.milliseconds < now - 30.days).isTrue()
    }
  }

  @Test
  fun givenAnAttachmentWithAMessageThatExpiresIn5Minutes_whenIGetAttachmentsThatNeedArchiveUpload_thenIDoNotExpectThatAttachment() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blobUncompressed, TransformProperties.empty())
    val message = createIncomingMessage(serverTime = 0.days, attachment = attachment, expiresIn = 5.minutes)
    val messageId = PirtchDatabase.messages.insertMessageInbox(message).map { it.messageId }.get()
    PirtchDatabase.attachments.setArchiveTransferState(AttachmentId(1L), AttachmentTable.ArchiveTransferState.NONE)
    PirtchDatabase.attachments.setTransferState(messageId, AttachmentId(1L), AttachmentTable.TRANSFER_PROGRESS_DONE)
    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(AttachmentId(1L), AttachmentTableTestUtil.createUploadResult(AttachmentId(1L)))

    // WHEN
    val attachments = PirtchDatabase.attachments.getAttachmentsThatNeedArchiveUpload()

    // THEN
    assertThat(attachments).isEmpty()
  }

  @Test
  fun givenAnAttachmentWithAMessageThatExpiresIn5Days_whenIGetAttachmentsThatNeedArchiveUpload_thenIDoExpectThatAttachment() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blobUncompressed, TransformProperties.empty())
    val message = createIncomingMessage(serverTime = 0.days, attachment = attachment, expiresIn = 5.days)
    val messageId = PirtchDatabase.messages.insertMessageInbox(message).map { it.messageId }.get()
    PirtchDatabase.attachments.setArchiveTransferState(AttachmentId(1L), AttachmentTable.ArchiveTransferState.NONE)
    PirtchDatabase.attachments.setTransferState(messageId, AttachmentId(1L), AttachmentTable.TRANSFER_PROGRESS_DONE)
    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(AttachmentId(1L), AttachmentTableTestUtil.createUploadResult(AttachmentId(1L)))

    // WHEN
    val attachments = PirtchDatabase.attachments.getAttachmentsThatNeedArchiveUpload()

    // THEN
    assertThat(attachments).isNotEmpty()
  }

  @Test
  fun givenAnAttachmentWithAMessageWithExpirationStartedThatExpiresIn5Days_whenIGetAttachmentsThatNeedArchiveUpload_thenIDoExpectThatAttachment() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blobUncompressed, TransformProperties.empty())
    val message = createIncomingMessage(serverTime = 0.days, attachment = attachment, expiresIn = 5.days)
    val messageId = PirtchDatabase.messages.insertMessageInbox(message).map { it.messageId }.get()
    PirtchDatabase.messages.markExpireStarted(messageId)
    PirtchDatabase.attachments.setArchiveTransferState(AttachmentId(1L), AttachmentTable.ArchiveTransferState.NONE)
    PirtchDatabase.attachments.setTransferState(messageId, AttachmentId(1L), AttachmentTable.TRANSFER_PROGRESS_DONE)
    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(AttachmentId(1L), AttachmentTableTestUtil.createUploadResult(AttachmentId(1L)))

    // WHEN
    val attachments = PirtchDatabase.attachments.getAttachmentsThatNeedArchiveUpload()

    // THEN
    assertThat(attachments).isNotEmpty()
  }

  @Test
  fun givenAnAttachmentWithALongTextAttachment_whenIGetAttachmentsThatNeedArchiveUpload_thenIDoNotExpectThatAttachment() {
    // GIVEN
    val uncompressData = byteArrayOf(1, 2, 3, 4, 5)
    val blobUncompressed = AppDependencies.blobs.forData(uncompressData).createForSingleSessionInMemory()
    val attachment = createAttachment(1, blobUncompressed, TransformProperties.empty(), contentType = MediaUtil.LONG_TEXT)
    val message = createIncomingMessage(serverTime = 0.days, attachment = attachment)
    val messageId = PirtchDatabase.messages.insertMessageInbox(message).map { it.messageId }.get()
    PirtchDatabase.attachments.setArchiveTransferState(AttachmentId(1L), AttachmentTable.ArchiveTransferState.NONE)
    PirtchDatabase.attachments.setTransferState(messageId, AttachmentId(1L), AttachmentTable.TRANSFER_PROGRESS_DONE)
    PirtchDatabase.attachments.finalizeAttachmentAfterUpload(AttachmentId(1L), AttachmentTableTestUtil.createUploadResult(AttachmentId(1L)))

    // WHEN
    val attachments = PirtchDatabase.attachments.getAttachmentsThatNeedArchiveUpload()

    // THEN
    assertThat(attachments).isEmpty()
  }

  /**
   * There's a race condition where the following was happening:
   *
   * 1. Receive attachment A
   * 2. Download attachment A
   * 3. Enqueue copy to archive job for A (old media name)
   * 4. Receive attachment B that is identical to A
   * 5. Dedupe B with A's data file but update A to match B's "newer" remote key
   * 6. Enqueue copy to archive job for B (new media name)
   * 7. Copy to archive for A succeeds for old media name, updating A and B to FINISHED
   * 8. Copy to archive for B for new media name early aborts because B is already marked FINISHED
   *
   * THe problem is Step 7 because it's marking attachments as archived but under the old media and not the new media name.
   *
   * This tests recreates the flow but ensures Step 7 doesn't mark A and B as finished so that Step 8 will not early abort and copy
   * B over with the new media name.
   */
  @Test
  fun givenAnDuplicateAttachmentPriorToCopyToArchive_whenICopyFirstAttachmentToArchive_thenIDoNotExpectBothAttachmentsToChangeArchiveStateToFinished() {
    val data = byteArrayOf(1, 2, 3, 4, 5)

    val attachment1 = createAttachmentPointer("remote-key-1".toByteArray(), data.size)
    val attachment2 = createAttachmentPointer("remote-key-2".toByteArray(), data.size)

    // Insert Message 1
    val message1Result = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment1)).get()
    val message1Id = message1Result.messageId
    val attachment1Id = message1Result.insertedAttachments!![attachment1]!!
    // AttachmentDownloadJob#onAdded
    PirtchDatabase.attachments.setTransferState(message1Id, attachment1Id, AttachmentTable.TRANSFER_PROGRESS_STARTED)

    // Insert Message 2
    val message2Result = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 1.days, attachment = attachment2)).get()
    val message2Id = message2Result.messageId
    val attachment2Id = message2Result.insertedAttachments!![attachment2]!!
    // AttachmentDownloadJob#onAdded
    PirtchDatabase.attachments.setTransferState(message2Id, attachment2Id, AttachmentTable.TRANSFER_PROGRESS_STARTED)

    // Finalize Attachment 1 download
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(message1Id, attachment1Id, ByteArrayInputStream(data))
    // CopyAttachmentToArchiveJob#onAdded
    PirtchDatabase.attachments.setArchiveTransferState(attachment1Id, AttachmentTable.ArchiveTransferState.COPY_PENDING)

    // Verify Attachment 1 data matches original Attachment 1 data from insert
    var dbAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    assertThat(dbAttachment1.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.COPY_PENDING)
    assertThat(dbAttachment1.remoteKey).isEqualTo(Base64.encodeWithPadding("remote-key-1".toByteArray()))

    val attachment1InitialRemoteKey = dbAttachment1.remoteKey!!
    val attachment1InitialPlaintextHash = dbAttachment1.dataHash!!

    // Finalize Attachment 2
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(message2Id, attachment2Id, ByteArrayInputStream(data))

    // Verify Attachment 1 data matches Attachment 2 data from insert and dedupe in finalize
    dbAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    var dbAttachment2 = PirtchDatabase.attachments.getAttachment(attachment2Id)!!
    assertThat(dbAttachment1.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(dbAttachment2.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(dbAttachment1.remoteKey).isEqualTo(dbAttachment2.remoteKey)
    assertThat(dbAttachment1.dataHash).isEqualTo(dbAttachment2.dataHash)

    val attachment2InitialRemoteKey = dbAttachment2.remoteKey!!
    val attachment2InitialPlaintextHash = dbAttachment2.dataHash!!

    // "Finish" Copy to Archive for Attachment 1
    PirtchDatabase.attachments.setArchiveTransferState(attachment1Id, attachment1InitialRemoteKey, attachment1InitialPlaintextHash, AttachmentTable.ArchiveTransferState.FINISHED)

    dbAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    dbAttachment2 = PirtchDatabase.attachments.getAttachment(attachment2Id)!!

    // Verify Attachment 1 and 2 are not updated as FINISHED since Attachment 1's media name parts have changed
    assertThat(dbAttachment1.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(dbAttachment2.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)

    // "Finish" Copy to Archive for Attachment 2
    PirtchDatabase.attachments.setArchiveTransferState(attachment2Id, attachment2InitialRemoteKey, attachment2InitialPlaintextHash, AttachmentTable.ArchiveTransferState.FINISHED)

    dbAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    dbAttachment2 = PirtchDatabase.attachments.getAttachment(attachment2Id)!!

    // Verify Attachment 1 and 2 are updated as FINISHED
    assertThat(dbAttachment1.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
    assertThat(dbAttachment2.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
  }

  @Test
  fun givenLocalBackupRestore_whenIFinalizeAttachment_thenIExpectArchiveStateNoneSoItGetsUploaded() {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)

    // Data is restored from a local backup file, not the archive CDN
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data), archiveRestore = true, restoredFromArchiveCdn = false)

    val result = PirtchDatabase.attachments.getAttachment(attachmentId)!!
    assertThat(result.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(result.archiveCdn).isNull()
  }

  @Test
  fun givenPermanentlyFailedThumbnail_whenIFinalizeAttachment_thenIExpectThumbnailStateNoneSoItCanBeArchivedAgain() {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)

    setDataHashEnd(attachmentId, "kMDoNIQjPGiuKzZHUCcLBiIF5wsvE7dqLKvvKG1JLmc=")
    PirtchDatabase.attachments.setArchiveThumbnailTransferState(attachmentId, AttachmentTable.ArchiveTransferState.PERMANENT_FAILURE)

    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data), archiveRestore = true, restoredFromArchiveCdn = true)

    // Local bytes are back, so the thumbnail is eligible for archiving again
    assertThat(PirtchDatabase.attachments.getArchiveThumbnailTransferState(attachmentId)).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
  }

  @Test
  fun givenPermanentlyFailedThumbnail_whenIFinalizeAnOrdinaryDownload_thenIExpectTheMarkToSurvive() {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.setArchiveThumbnailTransferState(attachmentId, AttachmentTable.ArchiveTransferState.PERMANENT_FAILURE)

    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data))

    assertThat(PirtchDatabase.attachments.getArchiveThumbnailTransferState(attachmentId)).isEqualTo(AttachmentTable.ArchiveTransferState.PERMANENT_FAILURE)
  }

  @Test
  fun givenFinishedThumbnail_whenIFinalizeAttachment_thenIExpectThumbnailStateUntouched() {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.setArchiveThumbnailTransferState(attachmentId, AttachmentTable.ArchiveTransferState.FINISHED)

    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data), archiveRestore = true, restoredFromArchiveCdn = true)

    // Only PERMANENT_FAILURE is lifted, an already-archived thumbnail keeps its state
    assertThat(PirtchDatabase.attachments.getArchiveThumbnailTransferState(attachmentId)).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
  }

  @Test
  fun givenArchiveCdnRestore_whenIFinalizeAttachment_thenIExpectArchiveStateFinished() {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)

    // Data is restored directly from the archive CDN
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data), archiveRestore = true, restoredFromArchiveCdn = true)

    val result = PirtchDatabase.attachments.getAttachment(attachmentId)!!
    assertThat(result.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
  }

  @Test
  fun givenAttachmentsWithMatchingMediaId_whenISetArchiveFinishedForMatchingMediaObjects_thenIExpectThoseAttachmentsToBeMarkedFinished() {
    // GIVEN
    val data1 = byteArrayOf(1, 2, 3, 4, 5)
    val data2 = byteArrayOf(6, 7, 8, 9, 10)
    val data3 = byteArrayOf(11, 12, 13, 14, 15)

    val attachment1 = createAttachmentPointer("remote-key-1".toByteArray(), data1.size)
    val attachment2 = createAttachmentPointer("remote-key-2".toByteArray(), data2.size)
    val attachment3 = createAttachmentPointer("remote-key-3".toByteArray(), data3.size)

    // Insert messages with attachments
    val message1Result = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment1)).get()
    val attachment1Id = message1Result.insertedAttachments!![attachment1]!!
    PirtchDatabase.attachments.setTransferState(message1Result.messageId, attachment1Id, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(message1Result.messageId, attachment1Id, ByteArrayInputStream(data1))

    val message2Result = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 1.days, attachment = attachment2)).get()
    val attachment2Id = message2Result.insertedAttachments!![attachment2]!!
    PirtchDatabase.attachments.setTransferState(message2Result.messageId, attachment2Id, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(message2Result.messageId, attachment2Id, ByteArrayInputStream(data2))

    val message3Result = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 2.days, attachment = attachment3)).get()
    val attachment3Id = message3Result.insertedAttachments!![attachment3]!!
    PirtchDatabase.attachments.setTransferState(message3Result.messageId, attachment3Id, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(message3Result.messageId, attachment3Id, ByteArrayInputStream(data3))

    // Ensure attachments are in NONE state
    assertThat(PirtchDatabase.attachments.getAttachment(attachment1Id)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(PirtchDatabase.attachments.getAttachment(attachment2Id)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
    assertThat(PirtchDatabase.attachments.getAttachment(attachment3Id)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)

    // Build media objects only for attachments 1 and 2 (not 3)
    val dbAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    val dbAttachment2 = PirtchDatabase.attachments.getAttachment(attachment2Id)!!

    val mediaId1 = MediaName.fromPlaintextHashAndRemoteKey(
      dbAttachment1.dataHash!!.decodeBase64OrThrow(),
      dbAttachment1.remoteKey!!.decodeBase64OrThrow()
    ).toMediaId(PirtchStore.backup.mediaRootBackupKey).encode()

    val mediaId2 = MediaName.fromPlaintextHashAndRemoteKey(
      dbAttachment2.dataHash!!.decodeBase64OrThrow(),
      dbAttachment2.remoteKey!!.decodeBase64OrThrow()
    ).toMediaId(PirtchStore.backup.mediaRootBackupKey).encode()

    val archivedMediaObjects = setOf(
      ArchivedMediaObject(mediaId = mediaId1, cdn = 5),
      ArchivedMediaObject(mediaId = mediaId2, cdn = 6)
    )

    // WHEN
    val updatedCount = PirtchDatabase.attachments.setArchiveFinishedForMatchingMediaObjects(archivedMediaObjects)

    // THEN
    assertThat(updatedCount).isEqualTo(2)

    val resultAttachment1 = PirtchDatabase.attachments.getAttachment(attachment1Id)!!
    val resultAttachment2 = PirtchDatabase.attachments.getAttachment(attachment2Id)!!
    val resultAttachment3 = PirtchDatabase.attachments.getAttachment(attachment3Id)!!

    // Attachments 1 and 2 should be FINISHED with their respective CDNs
    assertThat(resultAttachment1.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
    assertThat(resultAttachment1.archiveCdn).isEqualTo(5)

    assertThat(resultAttachment2.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.FINISHED)
    assertThat(resultAttachment2.archiveCdn).isEqualTo(6)

    // Attachment 3 should still be NONE (not in the set)
    assertThat(resultAttachment3.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
  }

  @Test
  fun givenEmptyMediaObjectsSet_whenISetArchiveFinishedForMatchingMediaObjects_thenIExpectZeroUpdates() {
    // GIVEN
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data))

    // WHEN
    val updatedCount = PirtchDatabase.attachments.setArchiveFinishedForMatchingMediaObjects(emptySet())

    // THEN
    assertThat(updatedCount).isEqualTo(0)
    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.archiveTransferState).isEqualTo(AttachmentTable.ArchiveTransferState.NONE)
  }

  @Test
  fun givenAlreadyFinishedAttachment_whenISetArchiveFinishedForMatchingMediaObjects_thenIExpectNoUpdate() {
    // GIVEN
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer("remote-key-1".toByteArray(), data.size)

    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = 0.days, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!
    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data))

    // Mark as already FINISHED
    PirtchDatabase.attachments.setArchiveTransferState(attachmentId, AttachmentTable.ArchiveTransferState.FINISHED)

    val dbAttachment = PirtchDatabase.attachments.getAttachment(attachmentId)!!
    val mediaId = MediaName.fromPlaintextHashAndRemoteKey(
      dbAttachment.dataHash!!.decodeBase64OrThrow(),
      dbAttachment.remoteKey!!.decodeBase64OrThrow()
    ).toMediaId(PirtchStore.backup.mediaRootBackupKey).encode()

    val archivedMediaObjects = setOf(
      ArchivedMediaObject(mediaId = mediaId, cdn = 5)
    )

    // WHEN
    val updatedCount = PirtchDatabase.attachments.setArchiveFinishedForMatchingMediaObjects(archivedMediaObjects)

    // THEN - should not update since already FINISHED
    assertThat(updatedCount).isEqualTo(0)
  }

  /**
   * Offloading deletes the only local copy, so it must be gated on evidence that came from the server. Being in the snapshot is our own bookkeeping. Only
   * last_seen_on_remote_snapshot_version is the part the CDN told us, so only it can authorize the delete.
   */
  @Test
  fun givenAnOffloadCandidateConfirmedOnTheCdn_whenIOptimize_thenIExpectItOffloaded() {
    val attachmentId = seedOffloadCandidate()
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = true)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow())

    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.transferState).isEqualTo(AttachmentTable.TRANSFER_RESTORE_OFFLOADED)
  }

  @Test
  fun givenAnOffloadCandidateNeverSeenOnTheCdn_whenIOptimize_thenIExpectItLeftAlone() {
    val attachmentId = seedOffloadCandidate()
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = false)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow())

    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.transferState).isEqualTo(AttachmentTable.TRANSFER_PROGRESS_DONE)
  }

  @Test
  fun givenNoCompletedReconciliation_whenIOptimize_thenIExpectNothingOffloaded() {
    val attachmentId = seedOffloadCandidate()
    commitSnapshotFor(attachmentId, markSeenOnRemote = true)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = -1, minimumAge = 30.days, now = pastTheOffloadWindow())

    assertThat(PirtchDatabase.attachments.getAttachment(attachmentId)!!.transferState).isEqualTo(AttachmentTable.TRANSFER_PROGRESS_DONE)
  }

  /**
   * Coverage across pages: if only the first page were processed, the overflow would silently never be reclaimed.
   */
  @Test
  fun givenMoreConfirmedCandidatesThanOnePage_whenIOptimize_thenIExpectEveryPageOffloaded() {
    val attachmentIds = List(TEST_PAGE_SIZE * 3) { seedOffloadCandidate() }
    val snapshotVersion = commitSnapshotForAll(attachmentIds, markSeenOnRemote = true)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow(), pageSize = TEST_PAGE_SIZE)

    assertThat(attachmentIds.count { isOffloaded(it) }).isEqualTo(attachmentIds.size)
  }

  /**
   * Termination when nothing is offloadable. Unconfirmed candidates stay eligible forever, so a loop that ran until the candidate query drained would spin here
   * and this test would hang rather than fail. Only the advancing id cursor ends it.
   */
  @Test
  fun givenMoreUnconfirmedCandidatesThanOnePage_whenIOptimize_thenIExpectItToTerminateAndOffloadNothing() {
    val attachmentIds = List(TEST_PAGE_SIZE * 3) { seedOffloadCandidate() }
    val snapshotVersion = commitSnapshotForAll(attachmentIds, markSeenOnRemote = false)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow(), pageSize = TEST_PAGE_SIZE)

    assertThat(attachmentIds.count { isOffloaded(it) }).isEqualTo(0)
  }

  /**
   * Stickers come back from their pack rather than the archive, so they are never offloaded no matter what the CDN confirms.
   */
  @Test
  fun givenAStickerOffloadCandidate_whenIOptimize_thenIExpectItLeftAlone() {
    val attachmentId = seedOffloadCandidate()
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = true)
    markAsSticker(attachmentId)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow())

    assertThat(isOffloaded(attachmentId)).isFalse()
  }

  /**
   * Offloading an image with no thumbnail would leave nothing at all to render in the conversation, so visual media has to keep a local thumbnail to qualify.
   */
  @Test
  fun givenAnImageOffloadCandidateWithNoThumbnail_whenIOptimize_thenIExpectItLeftAlone() {
    val attachmentId = seedOffloadCandidate(contentType = MediaUtil.IMAGE_JPEG)
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = true)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = pastTheOffloadWindow())

    assertThat(isOffloaded(attachmentId)).isFalse()
  }

  /**
   * Media the user just pulled back down would otherwise be offloaded again immediately, undoing the restore they asked for.
   */
  @Test
  fun givenARecentlyRestoredOffloadCandidate_whenIOptimize_thenIExpectItLeftAlone() {
    val attachmentId = seedOffloadCandidate()
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = true)
    val evaluatedAt = pastTheOffloadWindow()
    markRestoredAt(attachmentId, evaluatedAt)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = evaluatedAt)

    assertThat(isOffloaded(attachmentId)).isFalse()
  }

  @Test
  fun givenAnOffloadCandidateOnATooRecentMessage_whenIOptimize_thenIExpectItLeftAlone() {
    val attachmentId = seedOffloadCandidate()
    val snapshotVersion = commitSnapshotFor(attachmentId, markSeenOnRemote = true)

    PirtchDatabase.attachments.markEligibleAttachmentsAsOptimized(lastCompletedCrawlVersion = snapshotVersion, minimumAge = 30.days, now = System.currentTimeMillis())

    assertThat(isOffloaded(attachmentId)).isFalse()
  }

  /** Far enough ahead of the seeded message that both the offload age and the 7-day offload-restore window are satisfied. */
  private fun pastTheOffloadWindow(): Long = System.currentTimeMillis() + 60.days.inWholeMilliseconds

  /** A full locator, because a partial one makes reading the attachment back blow up on the sticker fields. */
  private fun markAsSticker(attachmentId: AttachmentId) {
    PirtchDatabase.rawDatabase
      .update(AttachmentTable.TABLE_NAME)
      .values(
        AttachmentTable.STICKER_ID to 7,
        AttachmentTable.STICKER_PACK_ID to "aa1111bbcc2222ddee3333ff44445555",
        AttachmentTable.STICKER_PACK_KEY to "YWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXoxMjM0NTY3ODkwYWI=",
        AttachmentTable.STICKER_EMOJI to ":)"
      )
      .where("${AttachmentTable.ID} = ?", attachmentId.id)
      .run()
  }

  private fun markRestoredAt(attachmentId: AttachmentId, restoredAt: Long) {
    PirtchDatabase.rawDatabase
      .update(AttachmentTable.TABLE_NAME)
      .values(AttachmentTable.OFFLOAD_RESTORED_AT to restoredAt)
      .where("${AttachmentTable.ID} = ?", attachmentId.id)
      .run()
  }

  private fun setDataHashEnd(attachmentId: AttachmentId, hashEnd: String) {
    PirtchDatabase.rawDatabase
      .update(AttachmentTable.TABLE_NAME)
      .values(AttachmentTable.DATA_HASH_END to hashEnd)
      .where("${AttachmentTable.ID} = ?", attachmentId.id)
      .run()
  }

  /** Defaults to a non-media content type, which keeps the candidate eligible without also having to generate a thumbnail file. */
  private fun seedOffloadCandidate(contentType: String = "application/pdf"): AttachmentId {
    val data = byteArrayOf(1, 2, 3, 4, 5)
    val attachment = createAttachmentPointer(Random.nextBytes(32), data.size, contentType = contentType)
    val messageResult = PirtchDatabase.messages.insertMessageInbox(createIncomingMessage(serverTime = System.currentTimeMillis().milliseconds, attachment = attachment)).get()
    val attachmentId = messageResult.insertedAttachments!![attachment]!!

    PirtchDatabase.attachments.setTransferState(messageResult.messageId, attachmentId, AttachmentTable.TRANSFER_PROGRESS_STARTED)
    PirtchDatabase.attachments.finalizeAttachmentAfterDownload(messageResult.messageId, attachmentId, ByteArrayInputStream(data))
    PirtchDatabase.attachments.setArchiveTransferState(attachmentId, AttachmentTable.ArchiveTransferState.FINISHED)

    return attachmentId
  }

  /**
   * Commits every entry in a single snapshot version. Calling [commitSnapshotFor] in a loop would not work: each commit bumps the version, leaving all but the
   * last entry below MAX_VERSION and therefore unconfirmable.
   */
  private fun commitSnapshotForAll(attachmentIds: List<AttachmentId>, markSeenOnRemote: Boolean): Long {
    val mediaIds: MutableList<String> = mutableListOf()
    val entries: MutableList<BackupMediaSnapshotTable.MediaEntry> = mutableListOf()

    for (attachmentId in attachmentIds) {
      val attachment = PirtchDatabase.attachments.getAttachment(attachmentId)!!
      val plaintextHash = attachment.dataHash!!.decodeBase64OrThrow()
      val remoteKey = attachment.remoteKey!!.decodeBase64OrThrow()
      val mediaId = MediaName.fromPlaintextHashAndRemoteKey(plaintextHash, remoteKey).toMediaId(PirtchStore.backup.mediaRootBackupKey).encode()

      mediaIds += mediaId
      entries += BackupMediaSnapshotTable.MediaEntry(mediaId = mediaId, cdn = 3, plaintextHash = plaintextHash, remoteKey = remoteKey, isThumbnail = false)
    }

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(entries)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val snapshotVersion = PirtchDatabase.backupMediaSnapshots.getCurrentSnapshotVersion()
    if (markSeenOnRemote) {
      PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(mediaIds, snapshotVersion)
    }

    return snapshotVersion
  }

  private fun isOffloaded(attachmentId: AttachmentId): Boolean {
    return PirtchDatabase.attachments.getAttachment(attachmentId)!!.transferState == AttachmentTable.TRANSFER_RESTORE_OFFLOADED
  }

  private fun commitSnapshotFor(attachmentId: AttachmentId, markSeenOnRemote: Boolean): Long {
    val attachment = PirtchDatabase.attachments.getAttachment(attachmentId)!!
    val plaintextHash = attachment.dataHash!!.decodeBase64OrThrow()
    val remoteKey = attachment.remoteKey!!.decodeBase64OrThrow()
    val mediaId = MediaName.fromPlaintextHashAndRemoteKey(plaintextHash, remoteKey).toMediaId(PirtchStore.backup.mediaRootBackupKey).encode()

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(
      listOf(BackupMediaSnapshotTable.MediaEntry(mediaId = mediaId, cdn = 3, plaintextHash = plaintextHash, remoteKey = remoteKey, isThumbnail = false))
    )
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val snapshotVersion = PirtchDatabase.backupMediaSnapshots.getCurrentSnapshotVersion()
    if (markSeenOnRemote) {
      PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(listOf(mediaId), snapshotVersion)
    }

    return snapshotVersion
  }

  private fun createIncomingMessage(
    serverTime: Duration,
    attachment: Attachment,
    expiresIn: Duration = Duration.ZERO
  ): IncomingMessage {
    return IncomingMessage(
      type = MessageType.NORMAL,
      from = harness.others[0],
      body = null,
      expiresIn = expiresIn.inWholeMilliseconds,
      sentTimeMillis = serverTime.inWholeMilliseconds,
      serverTimeMillis = serverTime.inWholeMilliseconds,
      receivedTimeMillis = serverTime.inWholeMilliseconds,
      attachments = listOf(attachment)
    )
  }

  private fun createAttachmentPointer(key: ByteArray, size: Int, contentType: String = MediaUtil.IMAGE_JPEG): Attachment {
    return PointerAttachment.forPointer(
      pointer = Optional.of(
        PirtchServiceAttachmentPointer(
          cdnNumber = 3,
          remoteId = PirtchServiceAttachmentRemoteId.V4("asdf"),
          contentType = contentType,
          key = key,
          size = Optional.of(size),
          preview = Optional.empty(),
          width = 2,
          height = 2,
          digest = Optional.of(byteArrayOf()),
          incrementalDigest = Optional.empty(),
          incrementalMacChunkSize = 0,
          fileName = Optional.of("file.jpg"),
          voiceNote = false,
          isBorderless = false,
          isGif = false,
          caption = Optional.empty(),
          blurHash = Optional.empty(),
          uploadTimestamp = 0,
          uuid = null
        )
      )
    ).get()
  }

  private fun createArchivedAttachment(localBackupKey: ByteArray? = null): Attachment {
    return ArchivedAttachment(
      contentType = "image/jpeg",
      size = 1024,
      cdn = 3,
      uploadTimestamp = 0,
      key = Random.nextBytes(8),
      cdnKey = "password",
      archiveCdn = 3,
      plaintextHash = Random.nextBytes(8),
      incrementalMac = Random.nextBytes(8),
      incrementalMacChunkSize = 8,
      width = 100,
      height = 100,
      caption = null,
      blurHash = null,
      voiceNote = false,
      borderless = false,
      stickerLocator = null,
      gif = false,
      quote = false,
      quoteTargetContentType = null,
      uuid = UUID.randomUUID(),
      fileName = null,
      localBackupKey = localBackupKey
    )
  }

  private fun createAttachment(id: Long, uri: Uri, transformProperties: TransformProperties, contentType: String = MediaUtil.IMAGE_JPEG): UriAttachment {
    return UriAttachmentBuilder.build(
      id,
      uri = uri,
      contentType = contentType,
      transformProperties = transformProperties
    )
  }

  private fun createHighQualityTransformProperties(): TransformProperties {
    return transformPropertiesForSentMediaQuality(Optional.empty(), SentMediaQuality.HIGH)
  }

  private fun createMediaStream(byteArray: ByteArray): MediaStream {
    return MediaStream(byteArray.inputStream(), MediaUtil.IMAGE_JPEG, 2, 2)
  }

  private fun getDigest(ciphertext: ByteArray): ByteArray {
    val digestStream = NoCipherOutputStream(NullOutputStream)
    ciphertext.inputStream().copyTo(digestStream)
    return digestStream.transmittedDigest
  }

  private fun encryptPrePaddedBytes(plaintext: ByteArray, key: ByteArray, iv: ByteArray): ByteArray {
    val outputStream = ByteArrayOutputStream()
    val cipherStream = AttachmentCipherOutputStream(key, iv, outputStream)
    plaintext.inputStream().copyTo(cipherStream)

    return outputStream.toByteArray()
  }

  private fun getTempFile(): File {
    val dir = InstrumentationRegistry.getInstrumentation().targetContext.getDir("temp", Context.MODE_PRIVATE)
    dir.mkdir()
    return File.createTempFile("transfer", ".mms", dir)
  }
}
