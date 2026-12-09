package org.thoughtcrime.securesms.database

import android.app.Application
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.database.count
import org.pirtch.core.util.readToSingleInt
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.backup.v2.ArchivedMediaObject
import org.thoughtcrime.securesms.database.BackupMediaSnapshotTable.MediaEntry
import org.thoughtcrime.securesms.testutil.MockAppDependenciesRule
import org.thoughtcrime.securesms.testutil.PirtchDatabaseRule

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class BackupMediaSnapshotTableTest {

  @get:Rule
  val appDependencies = MockAppDependenciesRule()

  @get:Rule
  val pirtchDatabaseRule = PirtchDatabaseRule()

  @Test
  fun givenAnEmptyTable_whenIWriteToTable_thenIExpectEmptyTable() {
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = 100))

    val count = getCountForLatestSnapshot(includeThumbnails = true)

    assertThat(count).isEqualTo(0)
  }

  @Test
  fun givenAnEmptyTable_whenIWriteToTableAndCommit_thenIExpectFilledTable() {
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = 100))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val count = getCountForLatestSnapshot(includeThumbnails = false)

    assertThat(count).isEqualTo(100)
  }

  @Test
  fun givenAnEmptyTable_whenIWriteToTableAndCommit_thenIExpectFilledTableWithThumbnails() {
    val inputCount = 100
    val countWithThumbnails = inputCount * 2

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = inputCount))
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = inputCount, thumbnail = true))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val count = getCountForLatestSnapshot(includeThumbnails = true)

    assertThat(count).isEqualTo(countWithThumbnails)
  }

  @Test
  fun givenAFilledTable_whenIReinsertObjects_thenIExpectUncommittedOverrides() {
    val initialCount = 100
    val additionalCount = 25

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = initialCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    // This relies on how the sequence of mediaIds is generated in tests -- the ones we generate here will have the mediaIds as the ones we generated above
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = additionalCount))

    val pendingCount = getCountForPending(includeThumbnails = false)
    val latestVersionCount = getCountForLatestSnapshot(includeThumbnails = false)

    assertThat(pendingCount).isEqualTo(additionalCount)
    assertThat(latestVersionCount).isEqualTo(initialCount)
  }

  @Test
  fun givenAFilledTable_whenIReinsertObjectsAndCommit_thenIExpectCommittedOverrides() {
    val initialCount = 100
    val additionalCount = 25

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = initialCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    // This relies on how the sequence of mediaIds is generated in tests -- the ones we generate here will have the mediaIds as the ones we generated above
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = additionalCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val pendingCount = getCountForPending(includeThumbnails = false)
    val latestVersionCount = getCountForLatestSnapshot(includeThumbnails = false)
    val totalCount = getTotalItemCount(includeThumbnails = false)

    assertThat(pendingCount).isEqualTo(0)
    assertThat(latestVersionCount).isEqualTo(additionalCount)
    assertThat(totalCount).isEqualTo(initialCount)
  }

  @Test
  fun givenAFilledTable_whenIInsertSimilarIdsAndCommitThenDelete_thenIExpectOnlyCommittedOverrides() {
    val initialCount = 100
    val additionalCount = 25

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = initialCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = additionalCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val page = PirtchDatabase.backupMediaSnapshots.getPageOfOldMediaEntries(pageSize = 1_000)
    PirtchDatabase.backupMediaSnapshots.deleteOldMediaObjects(page.map { it.mediaId })

    val total = getTotalItemCount(includeThumbnails = false)

    assertThat(total).isEqualTo(additionalCount)
  }

  @Test
  fun getMediaObjectsWithNonMatchingCdn_noMismatches() {
    val localData = listOf(
      createArchiveMediaItem(seed = 1, cdn = 1),
      createArchiveMediaItem(seed = 2, cdn = 2)
    )

    val remoteData = listOf(
      createArchiveMediaObject(seed = 1, cdn = 1),
      createArchiveMediaObject(seed = 2, cdn = 2)
    )

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(localData)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val mismatches = PirtchDatabase.backupMediaSnapshots.getMediaObjectsWithNonMatchingCdn(remoteData)
    assertThat(mismatches.size).isEqualTo(0)
  }

  @Test
  fun getMediaObjectsWithNonMatchingCdn_oneMismatch() {
    val localData = listOf(
      createArchiveMediaItem(seed = 1, cdn = 1),
      createArchiveMediaItem(seed = 2, cdn = 2)
    )

    val remoteData = listOf(
      createArchiveMediaObject(seed = 1, cdn = 1),
      createArchiveMediaObject(seed = 2, cdn = 99)
    )

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(localData)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val mismatches = PirtchDatabase.backupMediaSnapshots.getMediaObjectsWithNonMatchingCdn(remoteData)
    assertThat(mismatches.size).isEqualTo(1)
    assertThat(mismatches[0].cdn).isEqualTo(99)
    assertThat(mismatches[0].plaintextHash).isEqualTo(localData[1].plaintextHash)
    assertThat(mismatches[0].remoteKey).isEqualTo(localData[1].remoteKey)
  }

  @Test
  fun getMediaObjectsThatCantBeFound_allFound() {
    val localData = listOf(
      createArchiveMediaItem(seed = 1, cdn = 1),
      createArchiveMediaItem(seed = 2, cdn = 2)
    )

    val remoteData = listOf(
      createArchiveMediaObject(seed = 1, cdn = 1),
      createArchiveMediaObject(seed = 2, cdn = 2)
    )

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(localData)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val notFound = PirtchDatabase.backupMediaSnapshots.getMediaObjectsThatCantBeFound(remoteData)
    assertThat(notFound.size).isEqualTo(0)
  }

  @Test
  fun getMediaObjectsThatCantBeFound_oneMissing() {
    val localData = listOf(
      createArchiveMediaItem(seed = 1, cdn = 1),
      createArchiveMediaItem(seed = 2, cdn = 2)
    )

    val remoteData = listOf(
      createArchiveMediaObject(seed = 1, cdn = 1),
      createArchiveMediaObject(seed = 3, cdn = 2)
    )

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(localData)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val notFound = PirtchDatabase.backupMediaSnapshots.getMediaObjectsThatCantBeFound(remoteData)
    assertThat(notFound.size).isEqualTo(1)
    assertThat(notFound.first()).isEqualTo(remoteData[1])
  }

  @Test
  fun getCurrentSnapshotVersion_emptyTable() {
    val version = PirtchDatabase.backupMediaSnapshots.getCurrentSnapshotVersion()

    assertThat(version).isEqualTo(0)
  }

  @Test
  fun getCurrentSnapshotVersion_singleCommit() {
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = 100))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val version = PirtchDatabase.backupMediaSnapshots.getCurrentSnapshotVersion()

    assertThat(version).isEqualTo(1)
  }

  @Test
  fun getMediaObjectsLastSeenOnCdnBeforeSnapshotVersion_noneMarkedSeen() {
    val initialCount = 100

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(generateArchiveMediaItemSequence(count = initialCount))
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val notSeenCount = PirtchDatabase.backupMediaSnapshots.getMediaObjectsLastSeenOnCdnBeforeSnapshotVersion(1).count

    assertThat(notSeenCount).isEqualTo(initialCount)
  }

  @Test
  fun getMediaObjectsLastSeenOnCdnBeforeSnapshotVersion_someMarkedSeen() {
    val initialCount = 100
    val markSeenCount = 25

    val fullSizeItems = generateArchiveMediaItemSequence(count = initialCount, thumbnail = false)
    val thumbnailItems = generateArchiveMediaItemSequence(count = initialCount, thumbnail = true)

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(fullSizeItems)
    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(thumbnailItems)

    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val fullSizeIdsToMarkSeen = fullSizeItems.take(markSeenCount).map { it.mediaId }.toList()
    val thumbnailIdsToMarkSeen = thumbnailItems.take(markSeenCount).map { it.mediaId }.toList()

    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(fullSizeIdsToMarkSeen, 1)
    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(thumbnailIdsToMarkSeen, 1)

    val notSeenCount = PirtchDatabase.backupMediaSnapshots.getMediaObjectsLastSeenOnCdnBeforeSnapshotVersion(1).count

    val expectedOldCount = (initialCount * 2) - (markSeenCount * 2)

    assertThat(notSeenCount).isEqualTo(expectedOldCount)
  }

  /**
   * A reconciliation that completes while the snapshot is empty records version 0, and 0 is also the never-confirmed default, so the minimum must not be
   * satisfiable by rows the CDN has never confirmed. Otherwise offloading would delete the only local copy of unconfirmed media.
   */
  @Test
  fun getMediaIdsConfirmedOnCdn_neverSeenOnRemoteIsNotConfirmedEvenWhenMinimumIsZero() {
    val items = generateArchiveMediaItemSequence(count = 10)

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(items)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()

    val confirmed = PirtchDatabase.backupMediaSnapshots.getMediaIdsConfirmedOnCdn(items.map { it.mediaId }, minimumLastSeenSnapshotVersion = 0)

    assertThat(confirmed).isEmpty()
  }

  @Test
  fun getMediaIdsConfirmedOnCdn_seenOnRemoteIsConfirmed() {
    val items = generateArchiveMediaItemSequence(count = 10)

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(items)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()
    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(items.map { it.mediaId }, 1)

    val confirmed = PirtchDatabase.backupMediaSnapshots.getMediaIdsConfirmedOnCdn(items.map { it.mediaId }, minimumLastSeenSnapshotVersion = 1)

    assertThat(confirmed.size).isEqualTo(items.size)
  }

  /**
   * A reconciliation captures its snapshot version once and can resume days later, after further backups have committed. Replaying the version it captured must
   * not walk a confirmation backwards, and least of all to 0, which the prune reads as "the CDN has never had this".
   */
  @Test
  fun markSeenOnRemote_staleVersionDoesNotEraseNewerConfirmation() {
    val items = generateArchiveMediaItemSequence(count = 10)
    val mediaIds = items.map { it.mediaId }

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(items)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()
    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(mediaIds, 1)

    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(mediaIds, 0)

    val confirmed = PirtchDatabase.backupMediaSnapshots.getMediaIdsConfirmedOnCdn(mediaIds, minimumLastSeenSnapshotVersion = 1)

    assertThat(confirmed.size).isEqualTo(items.size)
  }

  @Test
  fun markSeenOnRemote_newerVersionAdvancesConfirmation() {
    val items = generateArchiveMediaItemSequence(count = 10)
    val mediaIds = items.map { it.mediaId }

    PirtchDatabase.backupMediaSnapshots.writePendingMediaEntries(items)
    PirtchDatabase.backupMediaSnapshots.commitPendingRows()
    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(mediaIds, 1)

    PirtchDatabase.backupMediaSnapshots.markSeenOnRemote(mediaIds, 2)

    val confirmed = PirtchDatabase.backupMediaSnapshots.getMediaIdsConfirmedOnCdn(mediaIds, minimumLastSeenSnapshotVersion = 2)

    assertThat(confirmed.size).isEqualTo(items.size)
  }

  private fun getTotalItemCount(includeThumbnails: Boolean): Int {
    return if (includeThumbnails) {
      PirtchDatabase.backupMediaSnapshots.readableDatabase
        .count()
        .from(BackupMediaSnapshotTable.TABLE_NAME)
        .run()
        .readToSingleInt(0)
    } else {
      PirtchDatabase.backupMediaSnapshots.readableDatabase
        .count()
        .from(BackupMediaSnapshotTable.TABLE_NAME)
        .where("${BackupMediaSnapshotTable.IS_THUMBNAIL} = 0")
        .run()
        .readToSingleInt(0)
    }
  }

  private fun getCountForLatestSnapshot(includeThumbnails: Boolean): Int {
    val thumbnailFilter = if (!includeThumbnails) {
      " AND ${BackupMediaSnapshotTable.IS_THUMBNAIL} = 0"
    } else {
      ""
    }

    return PirtchDatabase.backupMediaSnapshots.readableDatabase
      .count()
      .from(BackupMediaSnapshotTable.TABLE_NAME)
      .where("${BackupMediaSnapshotTable.SNAPSHOT_VERSION} = ${BackupMediaSnapshotTable.MAX_VERSION} AND ${BackupMediaSnapshotTable.SNAPSHOT_VERSION} != ${BackupMediaSnapshotTable.UNKNOWN_VERSION}" + thumbnailFilter)
      .run()
      .readToSingleInt(0)
  }

  private fun getCountForPending(includeThumbnails: Boolean): Int {
    val thumbnailFilter = if (!includeThumbnails) {
      " AND ${BackupMediaSnapshotTable.IS_THUMBNAIL} = 0"
    } else {
      ""
    }

    return PirtchDatabase.backupMediaSnapshots.readableDatabase
      .count()
      .from(BackupMediaSnapshotTable.TABLE_NAME)
      .where("${BackupMediaSnapshotTable.IS_PENDING} != 0" + thumbnailFilter)
      .run()
      .readToSingleInt(0)
  }

  private fun generateArchiveMediaItemSequence(count: Int, thumbnail: Boolean = false): Collection<MediaEntry> {
    return (1..count)
      .map { createArchiveMediaItem(it, thumbnail = thumbnail) }
      .toList()
  }

  private fun createArchiveMediaItem(seed: Int, thumbnail: Boolean = false, cdn: Int = 0): MediaEntry {
    return MediaEntry(
      mediaId = mediaId(seed, thumbnail),
      cdn = cdn,
      plaintextHash = intToByteArray(seed),
      remoteKey = intToByteArray(seed),
      isThumbnail = thumbnail
    )
  }

  private fun intToByteArray(value: Int): ByteArray {
    return byteArrayOf(
      (value shr 24).toByte(),
      (value shr 16).toByte(),
      (value shr 8).toByte(),
      value.toByte()
    )
  }

  private fun createArchiveMediaObject(seed: Int, thumbnail: Boolean = false, cdn: Int = 0): ArchivedMediaObject {
    return ArchivedMediaObject(
      mediaId = mediaId(seed, thumbnail),
      cdn = cdn
    )
  }

  fun mediaId(seed: Int, thumbnail: Boolean): String {
    return "media_id_${seed}_$thumbnail"
  }
}
