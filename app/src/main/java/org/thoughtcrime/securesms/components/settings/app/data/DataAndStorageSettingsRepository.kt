/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.pirtch.appsettings.dataandstorage.AutoDownloadMediaType
import org.pirtch.appsettings.dataandstorage.AutoDownloadNetwork
import org.pirtch.core.models.calls.CallDataMode
import org.pirtch.core.models.media.SentMediaQuality
import org.thoughtcrime.securesms.components.settings.app.storage.StorageUsageRepository
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.SettingsValues.ForceWebsocketMode
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.messages.IncomingMessageObserver
import org.thoughtcrime.securesms.util.AttachmentUtil

/**
 * All of the storage access behind [DataAndStorageSettingsViewModel].
 */
object DataAndStorageSettingsRepository {

  fun totalStorageUseBytes(): Flow<Long?> = StorageUsageRepository.instance.usage.map { it?.total }

  fun refreshStorageUsage() {
    StorageUsageRepository.instance.refresh()
  }

  fun getAutoDownload(network: AutoDownloadNetwork): Set<AutoDownloadMediaType> {
    val values = when (network) {
      AutoDownloadNetwork.MOBILE -> PirtchStore.settings.mobileMediaDownloadAllowed
      AutoDownloadNetwork.WIFI -> PirtchStore.settings.wifiMediaDownloadAllowed
      AutoDownloadNetwork.ROAMING -> PirtchStore.settings.roamingMediaDownloadAllowed
    }

    return values.mapNotNull { value -> AutoDownloadMediaType.entries.firstOrNull { it.storageValue == value } }.toSet()
  }

  fun setAutoDownload(network: AutoDownloadNetwork, mediaTypes: Set<AutoDownloadMediaType>) {
    val values = mediaTypes.map { it.storageValue }.toSet()
    when (network) {
      AutoDownloadNetwork.MOBILE -> PirtchStore.settings.mobileMediaDownloadAllowed = values
      AutoDownloadNetwork.WIFI -> PirtchStore.settings.wifiMediaDownloadAllowed = values
      AutoDownloadNetwork.ROAMING -> PirtchStore.settings.roamingMediaDownloadAllowed = values
    }
  }

  fun getAlwaysAutoDownloadedBytes(): Long = AttachmentUtil.SMALL_ATTACHMENT_SIZE.inWholeBytes

  fun getSentMediaQuality(): SentMediaQuality = PirtchStore.settings.sentMediaQuality

  fun setSentMediaQuality(quality: SentMediaQuality) {
    PirtchStore.settings.sentMediaQuality = quality
  }

  fun getCallDataMode(): CallDataMode = PirtchStore.settings.callDataMode

  fun setCallDataMode(mode: CallDataMode) {
    PirtchStore.settings.callDataMode = mode
    AppDependencies.pirtchCallManager.dataModeUpdate()
  }

  fun isStayConnectedInBackgroundEnabled(): Boolean = PirtchStore.settings.shouldStayConnectedInBackground()

  fun isPushAvailable(): Boolean = PirtchStore.account.fcmEnabled

  /** Stores the new mode and restarts the network so it takes effect. */
  suspend fun setStayConnectedInBackgroundEnabled(enabled: Boolean) {
    withContext(Dispatchers.Default) {
      PirtchStore.settings.forceWebsocketMode = if (enabled) ForceWebsocketMode.ENABLED_BY_USER else ForceWebsocketMode.DISABLED_BY_USER
      if (!enabled) {
        IncomingMessageObserver.stopForegroundService(AppDependencies.application)
      }
      AppDependencies.resetNetwork()
      AppDependencies.startNetwork()
    }
  }

  fun isProxyEnabled(): Boolean = PirtchStore.proxy.isProxyEnabled

  /** The discrete MIME type (the part before the "/") stored in [PirtchStore.settings] for each media type. */
  private val AutoDownloadMediaType.storageValue: String
    get() = when (this) {
      AutoDownloadMediaType.IMAGES -> "image"
      AutoDownloadMediaType.AUDIO -> "audio"
      AutoDownloadMediaType.VIDEO -> "video"
      AutoDownloadMediaType.DOCUMENTS -> "documents"
    }
}
