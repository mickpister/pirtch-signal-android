package org.thoughtcrime.securesms.database

import android.app.Application
import assertk.assertThat
import assertk.assertions.contains
import assertk.assertions.hasSize
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import com.squareup.wire.FieldEncoding
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8
import okio.ByteString.Companion.toByteString
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.database.deleteAll
import org.pirtch.core.database.select
import org.pirtch.core.models.database.FavoriteStickerSyncRecord
import org.pirtch.core.models.database.StickerRecord
import org.pirtch.core.util.Hex
import org.pirtch.core.util.readToSingleObject
import org.pirtch.core.util.requireNonNullString
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.database.model.IncomingSticker
import org.thoughtcrime.securesms.database.model.StickerPackId
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.storage.StorageSyncModels
import org.thoughtcrime.securesms.testutil.RecipientTestRule
import org.whispersystems.pirtchservice.api.storage.PirtchFavoriteStickerRecord
import org.whispersystems.pirtchservice.api.storage.PirtchHiddenStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.PirtchInstalledStickerPackRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.internal.storage.protos.FavoriteStickerRecord
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import org.thoughtcrime.securesms.database.model.StickerPackRecord as LocalStickerPackRecord
import org.whispersystems.pirtchservice.internal.storage.protos.HiddenStickerPackRecord as RemoteHiddenStickerPackRecord
import org.whispersystems.pirtchservice.internal.storage.protos.InstalledStickerPackRecord as RemoteInstalledStickerPackRecord

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class StickerTablesTest {

  @get:Rule
  val recipients = RecipientTestRule()

  private val packId1 = Hex.toStringCondensed(ByteArray(16) { 1 })
  private val packId2 = Hex.toStringCondensed(ByteArray(16) { 2 })
  private val packId3 = Hex.toStringCondensed(ByteArray(16) { 3 })
  private val packKey1 = Hex.toStringCondensed(ByteArray(32) { 1 })
  private val packKey2 = Hex.toStringCondensed(ByteArray(32) { 2 })
  private val packKey3 = Hex.toStringCondensed(ByteArray(32) { 3 })

  @Before
  fun setUp() {
    PirtchDatabase.stickers.writableDatabase.deleteAll(StickerTables.Sticker.TABLE_NAME)
    PirtchDatabase.stickers.writableDatabase.deleteAll(StickerTables.Pack.TABLE_NAME)
  }

  @Test
  fun `given an installed pack, when I get it for storage sync, then I expect a storage id and no tombstone`() {
    installPack(packId1, packKey1)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!

    assertThat(pack.installed).isTrue()
    assertThat(pack.deletedTimestampMs).isEqualTo(0)
    assertThat(pack.storageServiceId).isNotNull()
  }

  @Test
  fun `given two installed packs, when I install them, then I expect increasing positions`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)

    val pack1 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    val pack2 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId2))!!

    assertThat(pack2.position).isEqualTo(pack1.position + 1)
  }

  @Test
  fun `given an installed pack, when I uninstall it, then I expect a tombstone with a rotated storage id`() {
    installPack(packId1, packKey1)
    val originalId = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.storageServiceId!!

    PirtchDatabase.stickers.uninstallPack(packId1)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(pack.installed).isFalse()
    assertThat(pack.deletedTimestampMs).isNotEqualTo(0)
    assertThat(pack.position).isEqualTo(0)
    assertThat(pack.storageServiceId).isNotNull()
    assertThat(pack.storageServiceId).isNotEqualTo(originalId)
  }

  @Test
  fun `given a tombstoned pack, when I reinstall it, then I expect the tombstone cleared and the max position`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    PirtchDatabase.stickers.uninstallPack(packId1)

    PirtchDatabase.stickers.markPackAsInstalled(packId1, notify = false)

    val pack1 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    val pack2 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId2))!!
    assertThat(pack1.installed).isTrue()
    assertThat(pack1.deletedTimestampMs).isEqualTo(0)
    assertThat(pack1.position).isEqualTo(pack2.position + 1)
  }

  @Test
  fun `given a remote record, when I insert it locally, then I expect an installed pack with the remote storage id`() {
    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString(),
        position = 7
      )
    )

    PirtchDatabase.stickers.insertInstalledStickerPackFromStorageSync(remoteRecord)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(pack.installed).isTrue()
    assertThat(pack.position).isEqualTo(7)
    assertThat(pack.packKey.value).isEqualTo(packKey1)
    assertThat(pack.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given a deleted remote record, when I insert it locally, then I expect a tombstone`() {
    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        deletedAtTimestamp = 1000L
      )
    )

    PirtchDatabase.stickers.insertInstalledStickerPackFromStorageSync(remoteRecord)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(pack.installed).isFalse()
    assertThat(pack.deletedTimestampMs).isEqualTo(1000L)
    assertThat(pack.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given an installed pack, when I apply a deleted remote record, then I expect it to be uninstalled`() {
    installPack(packId1, packKey1)

    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        deletedAtTimestamp = 1000L
      )
    )

    PirtchDatabase.stickers.updateInstalledStickerPackFromStorageSync(remoteRecord)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(pack.installed).isFalse()
    assertThat(pack.deletedTimestampMs).isEqualTo(1000L)
    assertThat(pack.packKey.value).isEqualTo(packKey1)
    assertThat(pack.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given a tombstoned pack, when I apply an active remote record, then I expect it to be reinstalled`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString(),
        position = 5
      )
    )

    PirtchDatabase.stickers.updateInstalledStickerPackFromStorageSync(remoteRecord)

    val pack = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(pack.installed).isTrue()
    assertThat(pack.deletedTimestampMs).isEqualTo(0)
    assertThat(pack.position).isEqualTo(5)
    assertThat(pack.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given installed packs, when I update their storage sync ids, then I expect an updated map`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)

    val existingMap = PirtchDatabase.stickers.getInstalledStorageSyncIdsMap()
    existingMap.forEach { (id, _) ->
      PirtchDatabase.stickers.applyStorageIdUpdate(id, StorageId.forStickerPack(StorageSyncHelper.generateKey()))
    }
    val updatedMap = PirtchDatabase.stickers.getInstalledStorageSyncIdsMap()

    existingMap.forEach { (id, storageId) ->
      assertThat(updatedMap[id]).isNotEqualTo(storageId)
    }
  }

  @Test
  fun `given a pack deleted longer than the message queue time, when I clean up, then I expect it to not have a storage id`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    PirtchDatabase.stickers.removeStorageIdsFromOldDeletedPacks(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))

    assertThat(PirtchDatabase.stickers.getInstalledStorageSyncIds()).isEmpty()
    assertThat(PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.storageServiceId).isNull()
  }

  @Test
  fun `given installed packs, when I update the pack positions, then I expect display-order positions and rotated ids`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    installPack(packId3, packKey3)
    val originalIds = PirtchDatabase.stickers.getInstalledStorageSyncIdsMap()

    PirtchDatabase.stickers.updatePackPositions(
      listOf(
        localRecord(packId3, packKey3),
        localRecord(packId1, packKey1),
        localRecord(packId2, packKey2)
      )
    )

    val pack1 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    val pack2 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId2))!!
    val pack3 = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId3))!!

    assertThat(pack3.position).isEqualTo(0)
    assertThat(pack1.position).isEqualTo(1)
    assertThat(pack2.position).isEqualTo(2)

    val updatedIds = PirtchDatabase.stickers.getInstalledStorageSyncIdsMap()
    originalIds.forEach { (id, storageId) ->
      assertThat(updatedIds[id]).isNotEqualTo(storageId)
    }
  }

  @Test
  fun `given installed packs, when I get them, then I expect oldest first by ascending position`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    installPack(packId3, packKey3)

    assertThat(installedPackIds()).isEqualTo(listOf(packId1, packId2, packId3))
  }

  @Test
  fun `given reordered packs, when I get them, then I expect the requested display order`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    installPack(packId3, packKey3)

    PirtchDatabase.stickers.updatePackPositions(
      listOf(
        localRecord(packId1, packKey1),
        localRecord(packId3, packKey3),
        localRecord(packId2, packKey2)
      )
    )

    assertThat(installedPackIds()).isEqualTo(listOf(packId1, packId3, packId2))
  }

  @Test
  fun `given a sticker with no emoji, when I insert it, then I expect an empty emoji`() {
    installPack(packId1, packKey1)

    insertSticker(packId1, packKey1, stickerId = 1, emoji = null)

    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)!!.emoji).isEqualTo("")
  }

  @Test
  fun `given a sticker with no emoji, when I search by emoji, then I expect only the sticker that has one`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = null)
    insertSticker(packId1, packKey1, stickerId = 2, emoji = "\uD83D\uDC4D")

    val results = StickerTables.StickerRecordReader(PirtchDatabase.stickers.getStickersByEmoji("\uD83D\uDC4D")).use { reader ->
      generateSequence { reader.getNext() }.map { it.stickerId }.toList()
    }

    assertThat(results).isEqualTo(listOf(2))
  }

  @Test
  fun `given stickers in multiple packs, when I get downloaded sticker ids, then I expect only non-cover stickers in the requested pack`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")
    insertSticker(packId1, packKey1, stickerId = 2, emoji = "")
    installPack(packId2, packKey2)
    insertSticker(packId2, packKey2, stickerId = 3, emoji = "")

    assertThat(PirtchDatabase.stickers.getDownloadedStickerIds(packId1)).isEqualTo(setOf(1, 2))
  }

  @Test
  fun `given a sticker whose file is missing, when I get downloaded sticker ids, then I expect it excluded`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")
    insertSticker(packId1, packKey1, stickerId = 2, emoji = "")

    val filePath = PirtchDatabase.stickers.readableDatabase
      .select(StickerTables.Sticker.FILE_PATH)
      .from(StickerTables.Sticker.TABLE_NAME)
      .where("${StickerTables.Sticker.PACK_ID} = ? AND ${StickerTables.Sticker.STICKER_ID} = ? AND ${StickerTables.Sticker.COVER} = 0", packId1, "2")
      .run()
      .readToSingleObject { it.requireNonNullString(StickerTables.Sticker.FILE_PATH) }!!
    File(filePath).delete()

    assertThat(PirtchDatabase.stickers.getDownloadedStickerIds(packId1)).isEqualTo(setOf(1))
  }

  @Test
  fun `given a pack with no stickers, when I get downloaded sticker ids, then I expect none`() {
    installPack(packId1, packKey1)

    assertThat(PirtchDatabase.stickers.getDownloadedStickerIds(packId1)).isEmpty()
  }

  @Test
  fun `given an installed pack, when I insert a pack reference for it, then I expect it listed once`() {
    installPack(packId1, packKey1)

    PirtchDatabase.stickers.insertPackReference(packId1, packKey1)

    assertThat(installedPackIds()).isEqualTo(listOf(packId1))
  }

  @Test
  fun `given a pack reference, when I insert it again, then I expect the pack listed once`() {
    PirtchDatabase.stickers.insertPackReference(packId1, packKey1)

    PirtchDatabase.stickers.insertPackReference(packId1, packKey1)

    assertThat(installedPackIds()).isEqualTo(listOf(packId1))
  }

  @Test
  fun `given a sticker that is not stored, when I check if it is favorited, then I expect null`() {
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 1)).isNull()
  }

  @Test
  fun `given a sticker, when I favorite it, then I expect only favorited_at and a storage id to be set`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")

    PirtchDatabase.stickers.setFavorite(packId1, 1, isFavorite = true)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 1)).isEqualTo(true)
    assertThat(favorite.favoritedAt).isNotEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isEqualTo(0L)
    assertThat(favorite.storageId).isNotNull()
  }

  @Test
  fun `given a favorited sticker, when I unfavorite it, then I expect a tombstone with a rotated storage id`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    val originalStorageId = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!.storageId

    PirtchDatabase.stickers.setFavorite(packId1, 1, isFavorite = false)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 1)).isEqualTo(false)
    assertThat(favorite.favoritedAt).isEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isNotEqualTo(0L)
    assertThat(favorite.storageId).isNotNull()
    assertThat(favorite.storageId).isNotEqualTo(originalStorageId)
  }

  @Test
  fun `given favorited and unfavorited stickers, when I uninstall the pack, then I expect favorites and tombstones kept`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2)
    insertSticker(packId1, packKey1, stickerId = 3, emoji = "")

    PirtchDatabase.stickers.uninstallPack(packId1)

    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)).isNotNull()
    assertThat(PirtchDatabase.stickers.getSticker(packId1, 2, false)).isNotNull()
    assertThat(PirtchDatabase.stickers.getSticker(packId1, 3, false)).isNull()
  }

  @Test
  fun `given an unfavorited sticker whose tombstone expired, when I uninstall the pack, then I expect it deleted`() {
    installPack(packId1, packKey1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 1)
    PirtchDatabase.stickers.removeStorageIdsFromOldUnfavoritedStickers(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))

    PirtchDatabase.stickers.uninstallPack(packId1)

    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)).isNull()
  }

  @Test
  fun `given an unfavorited sticker in an uninstalled pack, when I reinstall the pack, then I expect it to keep its tombstone`() {
    installPack(packId1, packKey1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 1)
    val original = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    PirtchDatabase.stickers.uninstallPack(packId1)

    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(favorite.rowId).isEqualTo(original.rowId)
    assertThat(favorite.unfavoritedAt).isEqualTo(original.unfavoritedAt)
    assertThat(favorite.storageId).isEqualTo(original.storageId)
  }

  @Test
  fun `given a favorited sticker in an uninstalled pack, when I reinstall the pack, then I expect it to remain favorited`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")

    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 1)).isEqualTo(true)
  }

  @Test
  fun `given orphaned packs, when I delete orphaned packs, then I expect packs with favorites to be kept`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    installPack(packId2, packKey2)
    insertUnfavoritedSticker(packId2, packKey2, stickerId = 1)
    installPack(packId3, packKey3)
    insertSticker(packId3, packKey3, stickerId = 1, emoji = "")
    PirtchDatabase.stickers.uninstallPacks(setOf(StickerPackId(packId1), StickerPackId(packId2), StickerPackId(packId3)))
    PirtchDatabase.stickers.removeStorageIdsFromOldDeletedPacks(Long.MAX_VALUE)
    PirtchDatabase.stickers.removeStorageIdsFromOldUnfavoritedStickers(Long.MAX_VALUE)

    PirtchDatabase.stickers.deleteOrphanedPacks()

    assertThat(PirtchDatabase.stickers.getStickerPack(packId1)).isNotNull()
    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)).isNotNull()
    assertThat(PirtchDatabase.stickers.getStickerPack(packId2)).isNull()
    assertThat(PirtchDatabase.stickers.getStickerPack(packId3)).isNull()
  }

  @Test
  fun `given an unknown pack, when I insert a favorited sticker, then I expect it favorited in an uninstalled pack`() {
    insertDownloadedFavorite(packId1, packKey1, stickerId = 1)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(favorite.favoritedAt).isNotEqualTo(0L)
    assertThat(favorite.storageId).isNotNull()
    assertThat(PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.installed).isFalse()
    assertThat(installedPackIds()).isEmpty()
  }

  @Test
  fun `given an unfavorited sticker, when I insert it as favorited, then I expect it favorited again`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")
    PirtchDatabase.stickers.setFavorite(packId1, 1, isFavorite = false)

    insertDownloadedFavorite(packId1, packKey1, stickerId = 1)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(favorite.favoritedAt).isNotEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isEqualTo(0L)
    assertThat(PirtchDatabase.stickers.isPackInstalled(packId1)).isTrue()
  }

  @Test
  fun `given a favorited sticker from an unknown pack, when I delete orphaned packs, then I expect it to be kept`() {
    insertDownloadedFavorite(packId1, packKey1, stickerId = 1)

    PirtchDatabase.stickers.deleteOrphanedPacks()

    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)).isNotNull()
  }

  @Test
  fun `given favorited and unfavorited stickers, when I get the favorite count, then I expect only favorited stickers counted`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2)
    insertSticker(packId1, packKey1, stickerId = 3, emoji = "")

    assertThat(PirtchDatabase.stickers.getFavoriteCount()).isEqualTo(1)
  }

  @Test
  fun `given favorited and unfavorited stickers, when I get favorite storage sync ids, then I expect both`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2)
    insertSticker(packId1, packKey1, stickerId = 3, emoji = "")

    val ids = PirtchDatabase.stickers.getFavoriteStorageSyncIds()

    assertThat(ids).hasSize(2)
    assertThat(ids).contains(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!.storageId)
    assertThat(ids).contains(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 2)!!.storageId)
  }

  @Test
  fun `given favorited stickers, when I update their storage sync ids, then I expect an updated map`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 2)

    val existingMap = PirtchDatabase.stickers.getFavoriteStorageSyncIdsMap()
    existingMap.forEach { (rowId, _) ->
      PirtchDatabase.stickers.applyFavoriteStorageIdUpdate(rowId, StorageId.forFavoriteSticker(StorageSyncHelper.generateKey()))
    }
    val updatedMap = PirtchDatabase.stickers.getFavoriteStorageSyncIdsMap()

    assertThat(updatedMap).hasSize(2)
    existingMap.forEach { (rowId, storageId) ->
      assertThat(updatedMap[rowId]).isNotEqualTo(storageId)
    }
  }

  @Test
  fun `given a remote favorite for an unknown pack, when I insert it locally, then I expect a placeholder favorite in an uninstalled pack`() {
    val remoteRecord = remoteFavorite(packId1, packKey1, stickerId = 4, favoritedAt = 1000L)

    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteRecord)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    assertThat(favorite.favoritedAt).isEqualTo(1000L)
    assertThat(favorite.unfavoritedAt).isEqualTo(0L)
    assertThat(favorite.packKey).isEqualTo(packKey1)
    assertThat(favorite.storageId).isEqualTo(remoteRecord.id)
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 4)).isEqualTo(true)
    assertThat(PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.installed).isFalse()
    assertThat(favoriteStickerIds()).isEmpty()
  }

  @Test
  fun `given a deleted remote favorite for an unknown pack, when I insert it locally, then I expect a tombstone`() {
    val remoteRecord = remoteFavorite(packId1, packKey = null, stickerId = 4, deletedAt = 1000L)

    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteRecord)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    assertThat(favorite.favoritedAt).isEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isEqualTo(1000L)
    assertThat(favorite.storageId).isEqualTo(remoteRecord.id)
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 4)).isEqualTo(false)
  }

  @Test
  fun `given a placeholder from a deleted remote favorite, when I check for a file, then I expect none`() {
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey = null, stickerId = 4, deletedAt = 1000L))

    assertThat(PirtchDatabase.stickers.hasStickerFile(packId1, 4)).isFalse()
  }

  @Test
  fun `given a placeholder from a deleted remote favorite, when I insert it as favorited, then I expect it filled in with the pack key`() {
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey = null, stickerId = 4, deletedAt = 1000L))
    val rowId = PirtchDatabase.stickers.getSticker(packId1, 4, false)!!.rowId

    insertDownloadedFavorite(packId1, packKey1, stickerId = 4, emoji = "\uD83D\uDE00")

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    assertThat(favorite.rowId).isEqualTo(rowId)
    assertThat(favorite.favoritedAt).isNotEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isEqualTo(0L)
    assertThat(favorite.packKey).isEqualTo(packKey1)
    assertThat(PirtchDatabase.stickers.hasStickerFile(packId1, 4)).isTrue()
    assertThat(favoriteStickerIds()).isEqualTo(listOf(4))
  }

  @Test
  fun `given favorites over the limit, when I unfavorite the newest, then I expect the newest unfavorited with new storage ids`() {
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 1, favoritedAt = 1000L))
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 2, favoritedAt = 3000L))
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 3, favoritedAt = 2000L))
    val originalStorageId = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 2)!!.storageId

    val unfavorited = PirtchDatabase.stickers.unfavoriteNewestOverLimit(limit = 2)

    val newest = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 2)!!
    assertThat(unfavorited).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getFavoriteCount()).isEqualTo(2)
    assertThat(newest.favoritedAt).isEqualTo(0L)
    assertThat(newest.unfavoritedAt).isNotEqualTo(0L)
    assertThat(newest.storageId).isNotEqualTo(originalStorageId)
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 1)).isEqualTo(true)
    assertThat(PirtchDatabase.stickers.isFavorite(packId1, 3)).isEqualTo(true)
  }

  @Test
  fun `given favorites at the limit, when I unfavorite the newest, then I expect nothing unfavorited`() {
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 1, favoritedAt = 1000L))
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 2, favoritedAt = 2000L))

    val unfavorited = PirtchDatabase.stickers.unfavoriteNewestOverLimit(limit = 2)

    assertThat(unfavorited).isEqualTo(0)
    assertThat(PirtchDatabase.stickers.getFavoriteCount()).isEqualTo(2)
  }

  @Test
  fun `given a downloaded sticker, when I apply a remote favorite, then I expect it favorited in place`() {
    installPack(packId1, packKey1)
    insertSticker(packId1, packKey1, stickerId = 1, emoji = "")
    val rowId = PirtchDatabase.stickers.getSticker(packId1, 1, false)!!.rowId

    val remoteRecord = remoteFavorite(packId1, packKey1, stickerId = 1, favoritedAt = 1000L)
    PirtchDatabase.stickers.updateFavoriteFromStorageSync(remoteRecord)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(favorite.rowId).isEqualTo(rowId)
    assertThat(favorite.favoritedAt).isEqualTo(1000L)
    assertThat(favorite.storageId).isEqualTo(remoteRecord.id)
    assertThat(favoriteStickerIds()).isEqualTo(listOf(1))
  }

  @Test
  fun `given a favorited sticker, when I apply a deleted remote favorite, then I expect it unfavorited`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)

    val remoteRecord = remoteFavorite(packId1, packKey = null, stickerId = 1, deletedAt = 1000L)
    PirtchDatabase.stickers.updateFavoriteFromStorageSync(remoteRecord)

    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!
    assertThat(favorite.favoritedAt).isEqualTo(0L)
    assertThat(favorite.unfavoritedAt).isEqualTo(1000L)
    assertThat(favorite.packKey).isEqualTo(packKey1)
    assertThat(favorite.storageId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given an unfavorited sticker, when I clean up old tombstones, then I expect it to not have a storage id`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2)

    val removed = PirtchDatabase.stickers.removeStorageIdsFromOldUnfavoritedStickers(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))

    assertThat(removed).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!.storageId).isNotNull()
    assertThat(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 2)!!.storageId).isNull()
  }

  @Test
  fun `given an unfavorited sticker in an uninstalled pack, when I clean up old tombstones, then I expect it deleted`() {
    installPack(packId1, packKey1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    val removed = PirtchDatabase.stickers.removeStorageIdsFromOldUnfavoritedStickers(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))

    assertThat(removed).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getSticker(packId1, 1, false)).isNull()
  }

  @Test
  fun `given an unfavorited sticker missing from the remote manifest, when I remove local only tombstones, then I expect only it cleared`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1)
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2)

    val removed = PirtchDatabase.stickers.removeStorageIdsFromLocalOnlyUnfavoritedStickers(PirtchDatabase.stickers.getFavoriteStorageSyncIds())

    assertThat(removed).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 1)!!.storageId).isNotNull()
    assertThat(PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 2)!!.storageId).isNull()
  }

  @Test
  fun `given an unfavorited sticker in an uninstalled pack, when I search by emoji, then I expect it not returned`() {
    installPack(packId1, packKey1)
    insertFavoritedSticker(packId1, packKey1, stickerId = 1, emoji = "\uD83D\uDE00")
    insertUnfavoritedSticker(packId1, packKey1, stickerId = 2, emoji = "\uD83D\uDE00")
    PirtchDatabase.stickers.uninstallPack(packId1)

    val results = StickerTables.StickerRecordReader(PirtchDatabase.stickers.getStickersByEmoji("\uD83D\uDE00")).use { reader ->
      reader.asSequence().map { it.stickerId }.toList()
    }

    assertThat(results).isEqualTo(listOf(1))
  }

  @Test
  fun `given a remote favorite with unknown fields, when I apply it and read it back, then I expect the unknown fields preserved`() {
    val unknownFields = FavoriteStickerRecord(stickerId = 99).newBuilder()
      .addUnknownField(100, FieldEncoding.LENGTH_DELIMITED, "future".encodeUtf8())
      .build()
      .unknownFields
    val base = remoteFavorite(packId1, packKey1, stickerId = 4, favoritedAt = 1000L)
    val remoteRecord = base.copy(proto = base.proto.newBuilder().addUnknownFields(unknownFields).build())

    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteRecord)

    val local = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    val roundTripped = StorageSyncModels.localToRemoteFavoriteSticker(local, remoteRecord.id.raw)
    assertThat(local.storageServiceProto).isNotNull()
    assertThat(roundTripped.proto.unknownFields).isEqualTo(unknownFields)
    assertThat(roundTripped.proto.favoritedAtTimestamp).isEqualTo(1000L)
    assertThat(roundTripped.proto.stickerId).isEqualTo(4)
  }

  @Test
  fun `given a synced favorite placeholder, when its image is downloaded with manifest details, then I expect it filled in place`() {
    PirtchDatabase.stickers.insertFavoriteFromStorageSync(remoteFavorite(packId1, packKey1, stickerId = 4, favoritedAt = 1000L))
    val placeholder = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    assertThat(favoriteStickerIds()).isEmpty()

    PirtchDatabase.stickers.insertSticker(
      sticker = IncomingSticker(packId1, packKey1, "", "", 4, "\uD83D\uDE00", "image/apng", false, false),
      dataStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
      notify = false,
      updatePack = false
    )

    val sticker = PirtchDatabase.stickers.getSticker(packId1, 4, false)!!
    val favorite = PirtchDatabase.stickers.getFavoriteForStorageSync(StickerPackId(packId1), 4)!!
    assertThat(sticker.rowId).isEqualTo(placeholder.rowId)
    assertThat(sticker.emoji).isEqualTo("\uD83D\uDE00")
    assertThat(sticker.contentType).isEqualTo("image/apng")
    assertThat(favorite.favoritedAt).isEqualTo(1000L)
    assertThat(favorite.storageId).isEqualTo(placeholder.storageId)
    assertThat(favoriteStickerIds()).isEqualTo(listOf(4))
  }

  private val FavoriteStickerSyncRecord.storageId: StorageId?
    get() = storageServiceId?.let { StorageId.forFavoriteSticker(it) }

  private fun favoriteStickerIds(): List<Int> {
    return StickerTables.StickerRecordReader(PirtchDatabase.stickers.getFavoriteStickers()).use { reader ->
      reader.asSequence().map { it.stickerId }.toList()
    }
  }

  private fun remoteFavorite(packId: String, packKey: String?, stickerId: Int, favoritedAt: Long = 0L, deletedAt: Long = 0L): PirtchFavoriteStickerRecord {
    return PirtchFavoriteStickerRecord(
      StorageId.forFavoriteSticker(StorageSyncHelper.generateKey()),
      FavoriteStickerRecord(
        packId = Hex.fromStringCondensed(packId).toByteString(),
        packKey = packKey?.let { Hex.fromStringCondensed(it).toByteString() } ?: ByteString.EMPTY,
        stickerId = stickerId,
        favoritedAtTimestamp = favoritedAt,
        deletedAtTimestamp = deletedAt
      )
    )
  }

  @Test
  fun `given an uninstalled pack, when I hide it, then I expect it hidden`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    assertThat(PirtchDatabase.stickers.getStickerPack(packId1)!!.isHidden).isTrue()
  }

  @Test
  fun `given an installed pack, when I hide it, then I expect it uninstalled and hidden`() {
    installPack(packId1, packKey1)

    val uninstalled = PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    val pack = PirtchDatabase.stickers.getStickerPack(packId1)!!
    assertThat(uninstalled).isTrue()
    assertThat(pack.isInstalled).isFalse()
    assertThat(pack.isHidden).isTrue()
  }

  @Test
  fun `given a hidden pack, when I unhide it, then I expect it not hidden`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    PirtchDatabase.stickers.unhidePack(StickerPackId(packId1))

    assertThat(PirtchDatabase.stickers.getStickerPack(packId1)!!.isHidden).isFalse()
  }

  @Test
  fun `given a hidden pack, when I install it, then I expect it not hidden`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    PirtchDatabase.stickers.markPackAsInstalled(packId1, notify = false)

    assertThat(PirtchDatabase.stickers.getStickerPack(packId1)!!.isHidden).isFalse()
  }

  @Test
  fun `given a hidden pack, when I install it, then I expect an unhidden tombstone and an unchanged installed storage id`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    val originalHiddenId = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!.storageServiceId!!

    PirtchDatabase.stickers.markPackAsInstalled(packId1, notify = false)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    val installed = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isFalse()
    assertThat(hidden.unhiddenTimestampMs).isNotEqualTo(0)
    assertThat(hidden.storageServiceId).isNotEqualTo(originalHiddenId)
    assertThat(installed.installed).isTrue()
    assertThat(installed.storageServiceId).isNotEqualTo(hidden.storageServiceId)
  }

  @Test
  fun `given a pack that was never hidden, when I install it, then I expect no hidden storage id`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    PirtchDatabase.stickers.markPackAsInstalled(packId1, notify = false)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.unhiddenTimestampMs).isEqualTo(0)
    assertThat(hidden.storageServiceId).isNull()
  }

  @Test
  fun `given an unknown pack, when I insert a remote hidden record, then I expect a hidden placeholder that is not listed or downloaded`() {
    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString()
      )
    )

    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(remoteRecord)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isTrue()
    assertThat(hidden.packKey.value).isEqualTo(packKey1)
    assertThat(hidden.storageServiceId).isEqualTo(remoteRecord.id)
    assertThat(PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.installed).isFalse()
    assertThat(PirtchDatabase.stickers.getStickerPack(packId1)).isNull()
  }

  @Test
  fun `given an installed pack, when I insert a remote hidden record, then I expect it uninstalled and hidden with a rotated installed storage id`() {
    installPack(packId1, packKey1)
    val originalInstalledId = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.storageServiceId

    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString()
      )
    )

    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(remoteRecord)

    val installed = PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!
    assertThat(installed.installed).isFalse()
    assertThat(installed.deletedTimestampMs).isNotEqualTo(0L)
    assertThat(installed.storageServiceId).isNotEqualTo(originalInstalledId)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isTrue()
    assertThat(hidden.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given an uninstalled pack, when I insert a remote hidden record, then I expect it hidden with the remote storage id`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)

    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString()
      )
    )

    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(remoteRecord)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isTrue()
    assertThat(hidden.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given an installed pack, when I apply an unhidden remote record, then I expect it to stay installed`() {
    installPack(packId1, packKey1)

    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        unhiddenAtTimestamp = 1000L
      )
    )

    PirtchDatabase.stickers.updateHiddenPackFromStorageSync(remoteRecord)

    assertThat(PirtchDatabase.stickers.getInstalledPackForStorageSync(StickerPackId(packId1))!!.installed).isTrue()
    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!.hidden).isFalse()
  }

  @Test
  fun `given a hidden placeholder, when the pack is later received, then I expect it to stay hidden`() {
    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString()
      )
    )
    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(remoteRecord)

    insertSticker(packId1, packKey1, stickerId = 0, emoji = "", isCover = true, isInstalled = false)

    val pack = PirtchDatabase.stickers.getStickerPack(packId1)!!
    assertThat(pack.isHidden).isTrue()
    assertThat(pack.isInstalled).isFalse()
    assertThat(pack.title).isEqualTo("Title")
  }

  @Test
  fun `given a hidden pack, when I apply an unhidden remote record, then I expect it unhidden with the remote storage id`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.uninstallPack(packId1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        unhiddenAtTimestamp = 1000L
      )
    )

    PirtchDatabase.stickers.updateHiddenPackFromStorageSync(remoteRecord)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isFalse()
    assertThat(hidden.unhiddenTimestampMs).isEqualTo(1000L)
    assertThat(hidden.packKey.value).isEqualTo(packKey1)
    assertThat(hidden.storageServiceId).isEqualTo(remoteRecord.id)
  }

  @Test
  fun `given a hidden pack, when I apply a deleted remote installed record, then I expect it to stay hidden`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        deletedAtTimestamp = 1000L
      )
    )

    PirtchDatabase.stickers.updateInstalledStickerPackFromStorageSync(remoteRecord)

    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!.hidden).isTrue()
  }

  @Test
  fun `given a hidden pack, when I apply an active remote installed record, then I expect an unhidden tombstone`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))

    val remoteRecord = PirtchInstalledStickerPackRecord(
      StorageId.forStickerPack(byteArrayOf(1, 2, 3)),
      RemoteInstalledStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString(),
        position = 1
      )
    )

    PirtchDatabase.stickers.updateInstalledStickerPackFromStorageSync(remoteRecord)

    val hidden = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!
    assertThat(hidden.hidden).isFalse()
    assertThat(hidden.unhiddenTimestampMs).isNotEqualTo(0)
  }

  @Test
  fun `given hidden packs, when I update their hidden storage sync ids, then I expect an updated map`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    PirtchDatabase.stickers.hidePack(StickerPackId(packId2))

    val existingMap = PirtchDatabase.stickers.getHiddenPacksStorageSyncIdsMap()
    existingMap.forEach { (id, _) ->
      PirtchDatabase.stickers.applyHiddenPackStorageIdUpdate(id, StorageId.forHiddenStickerPack(StorageSyncHelper.generateKey()))
    }
    val updatedMap = PirtchDatabase.stickers.getHiddenPacksStorageSyncIdsMap()

    assertThat(existingMap.keys).isEqualTo(setOf(StickerPackId(packId1), StickerPackId(packId2)))
    existingMap.forEach { (id, storageId) ->
      assertThat(updatedMap[id]).isNotEqualTo(storageId)
    }
  }

  @Test
  fun `given an unhidden pack, when I clean up old tombstones, then I expect only it to not have a hidden storage id`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    PirtchDatabase.stickers.hidePack(StickerPackId(packId2))
    PirtchDatabase.stickers.unhidePack(StickerPackId(packId2))

    val removed = PirtchDatabase.stickers.removeStorageIdsFromOldUnhiddenPacks(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(1))

    assertThat(removed).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!.storageServiceId).isNotNull()
    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId2))!!.storageServiceId).isNull()
  }

  @Test
  fun `given an unhidden pack missing from the remote manifest, when I remove local only tombstones, then I expect only it cleared`() {
    installPack(packId1, packKey1)
    installPack(packId2, packKey2)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    PirtchDatabase.stickers.hidePack(StickerPackId(packId2))
    PirtchDatabase.stickers.unhidePack(StickerPackId(packId2))

    val removed = PirtchDatabase.stickers.removeStorageIdsFromLocalOnlyUnhiddenPacks(PirtchDatabase.stickers.getHiddenPacksStorageSyncIds())

    assertThat(removed).isEqualTo(1)
    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!.storageServiceId).isNotNull()
    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId2))!!.storageServiceId).isNull()
  }

  @Test
  fun `given a hidden pack with no references, when I delete orphaned packs, then I expect it kept`() {
    val remoteRecord = PirtchHiddenStickerPackRecord(
      StorageId.forHiddenStickerPack(byteArrayOf(1, 2, 3)),
      RemoteHiddenStickerPackRecord(
        packId = Hex.fromStringCondensed(packId1).toByteString(),
        packKey = Hex.fromStringCondensed(packKey1).toByteString()
      )
    )
    PirtchDatabase.stickers.insertHiddenPackFromStorageSync(remoteRecord)

    PirtchDatabase.stickers.deleteOrphanedPacks()

    assertThat(PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))).isNotNull()
  }

  @Test
  fun `given a hidden pack, when I convert it to a remote record, then I expect the pack key and no unhidden timestamp`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    val local = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!

    val remote = StorageSyncModels.localToRemoteHiddenStickerPack(local, local.storageServiceId!!.raw)

    assertThat(remote.proto.packId).isEqualTo(Hex.fromStringCondensed(packId1).toByteString())
    assertThat(remote.proto.packKey).isEqualTo(Hex.fromStringCondensed(packKey1).toByteString())
    assertThat(remote.proto.unhiddenAtTimestamp).isEqualTo(0)
  }

  @Test
  fun `given an unhidden pack, when I convert it to a remote record, then I expect no pack key and an unhidden timestamp`() {
    installPack(packId1, packKey1)
    PirtchDatabase.stickers.hidePack(StickerPackId(packId1))
    PirtchDatabase.stickers.unhidePack(StickerPackId(packId1))
    val local = PirtchDatabase.stickers.getHiddenPackForStorageSync(StickerPackId(packId1))!!

    val remote = StorageSyncModels.localToRemoteHiddenStickerPack(local, local.storageServiceId!!.raw)

    assertThat(remote.proto.packKey).isEqualTo(ByteString.EMPTY)
    assertThat(remote.proto.unhiddenAtTimestamp).isEqualTo(local.unhiddenTimestampMs)
  }

  private fun installedPackIds(): List<String> {
    return StickerTables.StickerPackRecordReader(PirtchDatabase.stickers.getInstalledStickerPacks()).use { reader ->
      reader.asSequence().map { it.packId }.toList()
    }
  }

  private fun installPack(packId: String, packKey: String) {
    insertSticker(packId, packKey, stickerId = 0, emoji = "", isCover = true)
  }

  private fun insertSticker(packId: String, packKey: String, stickerId: Int, emoji: String?, isCover: Boolean = false, isInstalled: Boolean = true) {
    PirtchDatabase.stickers.insertSticker(
      sticker = IncomingSticker(
        packId = packId,
        packKey = packKey,
        packTitle = "Title",
        packAuthor = "Author",
        stickerId = stickerId,
        emoji = emoji,
        contentType = "image/webp",
        isCover = isCover,
        isInstalled = isInstalled
      ),
      dataStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
      notify = false
    )
  }

  private fun insertFavoritedSticker(packId: String, packKey: String, stickerId: Int, emoji: String = "") {
    insertSticker(packId, packKey, stickerId, emoji)
    PirtchDatabase.stickers.setFavorite(packId, stickerId, isFavorite = true)
  }

  private fun insertUnfavoritedSticker(packId: String, packKey: String, stickerId: Int, emoji: String = "") {
    insertFavoritedSticker(packId, packKey, stickerId, emoji)
    PirtchDatabase.stickers.setFavorite(packId, stickerId, isFavorite = false)
  }

  private fun insertDownloadedFavorite(packId: String, packKey: String, stickerId: Int, emoji: String = "") {
    PirtchDatabase.stickers.insertFavorite(packId, packKey, stickerId, emoji, contentType = "image/webp", dataStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)))
  }

  private fun localRecord(packId: String, packKey: String): LocalStickerPackRecord {
    return LocalStickerPackRecord(
      packId = packId,
      packKey = packKey,
      title = "Title",
      author = "Author",
      cover = StickerRecord(rowId = 1, packId = packId, packKey = packKey, stickerId = 0, emoji = "", contentType = "image/webp", size = 4, isCover = true),
      isInstalled = true
    )
  }
}
