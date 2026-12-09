/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api.storage

import org.whispersystems.pirtchservice.internal.storage.protos.AccountRecord
import org.whispersystems.pirtchservice.internal.storage.protos.CallLinkRecord
import org.whispersystems.pirtchservice.internal.storage.protos.ChatFolderRecord
import org.whispersystems.pirtchservice.internal.storage.protos.ContactRecord
import org.whispersystems.pirtchservice.internal.storage.protos.FavoriteStickerRecord
import org.whispersystems.pirtchservice.internal.storage.protos.GroupV1Record
import org.whispersystems.pirtchservice.internal.storage.protos.GroupV2Record
import org.whispersystems.pirtchservice.internal.storage.protos.HiddenStickerPackRecord
import org.whispersystems.pirtchservice.internal.storage.protos.InstalledStickerPackRecord
import org.whispersystems.pirtchservice.internal.storage.protos.NotificationProfile
import org.whispersystems.pirtchservice.internal.storage.protos.StorageRecord
import org.whispersystems.pirtchservice.internal.storage.protos.StoryDistributionListRecord

fun ContactRecord.toPirtchContactRecord(storageId: StorageId): PirtchContactRecord {
  return PirtchContactRecord(storageId, this)
}

fun AccountRecord.toPirtchAccountRecord(storageId: StorageId): PirtchAccountRecord {
  return PirtchAccountRecord(storageId, this)
}

fun AccountRecord.Builder.toPirtchAccountRecord(storageId: StorageId): PirtchAccountRecord {
  return PirtchAccountRecord(storageId, this.build())
}

fun GroupV1Record.toPirtchGroupV1Record(storageId: StorageId): PirtchGroupV1Record {
  return PirtchGroupV1Record(storageId, this)
}

fun GroupV2Record.toPirtchGroupV2Record(storageId: StorageId): PirtchGroupV2Record {
  return PirtchGroupV2Record(storageId, this)
}

fun StoryDistributionListRecord.toPirtchStoryDistributionListRecord(storageId: StorageId): PirtchStoryDistributionListRecord {
  return PirtchStoryDistributionListRecord(storageId, this)
}

fun CallLinkRecord.toPirtchCallLinkRecord(storageId: StorageId): PirtchCallLinkRecord {
  return PirtchCallLinkRecord(storageId, this)
}

fun ChatFolderRecord.toPirtchChatFolderRecord(storageId: StorageId): PirtchChatFolderRecord {
  return PirtchChatFolderRecord(storageId, this)
}

fun NotificationProfile.toPirtchNotificationProfileRecord(storageId: StorageId): PirtchNotificationProfileRecord {
  return PirtchNotificationProfileRecord(storageId, this)
}

fun InstalledStickerPackRecord.toPirtchInstalledStickerPackRecord(storageId: StorageId): PirtchInstalledStickerPackRecord {
  return PirtchInstalledStickerPackRecord(storageId, this)
}

fun HiddenStickerPackRecord.toPirtchHiddenStickerPackRecord(storageId: StorageId): PirtchHiddenStickerPackRecord {
  return PirtchHiddenStickerPackRecord(storageId, this)
}

fun FavoriteStickerRecord.toPirtchFavoriteStickerRecord(storageId: StorageId): PirtchFavoriteStickerRecord {
  return PirtchFavoriteStickerRecord(storageId, this)
}

fun PirtchContactRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(contact = this.proto))
}

fun PirtchGroupV1Record.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(groupV1 = this.proto))
}

fun PirtchGroupV2Record.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(groupV2 = this.proto))
}

fun PirtchAccountRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(account = this.proto))
}

fun PirtchStoryDistributionListRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(storyDistributionList = this.proto))
}

fun PirtchCallLinkRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(callLink = this.proto))
}

fun PirtchChatFolderRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(chatFolder = this.proto))
}

fun PirtchNotificationProfileRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(notificationProfile = this.proto))
}

fun PirtchInstalledStickerPackRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(installedStickerPack = this.proto))
}

fun PirtchFavoriteStickerRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(favoriteSticker = this.proto))
}

fun PirtchHiddenStickerPackRecord.toPirtchStorageRecord(): PirtchStorageRecord {
  return PirtchStorageRecord(id, StorageRecord(hiddenStickerPack = this.proto))
}
