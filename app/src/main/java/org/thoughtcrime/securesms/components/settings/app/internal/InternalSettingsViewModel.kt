package org.thoughtcrime.securesms.components.settings.app.internal

import android.content.Context
import androidx.lifecycle.LiveData
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import io.reactivex.rxjava3.core.Observable
import org.pirtch.remoteconfig.RemoteConfig
import org.signal.ringrtc.CallManager
import org.thoughtcrime.securesms.components.settings.DividerPreference
import org.thoughtcrime.securesms.components.settings.PreferenceModel
import org.thoughtcrime.securesms.components.settings.SectionHeaderPreference
import org.thoughtcrime.securesms.database.model.RemoteMegaphoneRecord
import org.thoughtcrime.securesms.jobs.StoryOnboardingDownloadJob
import org.thoughtcrime.securesms.keyvalue.InternalValues
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.stories.Stories
import org.thoughtcrime.securesms.util.adapter.mapping.MappingModel
import org.thoughtcrime.securesms.util.adapter.mapping.MappingModelList
import org.thoughtcrime.securesms.util.livedata.Store
import java.util.Locale

class InternalSettingsViewModel(private val repository: InternalSettingsRepository) : ViewModel() {
  private val preferenceDataStore = PirtchStore.getPreferenceDataStore()

  private val store = Store(getState())

  init {
    repository.getEmojiVersionInfo { version ->
      store.update { it.copy(emojiVersion = version) }
    }

    val pendingOneTimeDonation: Observable<Boolean> = PirtchStore.inAppPayments.observablePendingOneTimeDonation
      .distinctUntilChanged()
      .map { it.isPresent }

    store.update(pendingOneTimeDonation) { pending, state ->
      state.copy(hasPendingOneTimeDonation = pending)
    }
  }

  val state: LiveData<InternalSettingsState> = store.stateLiveData

  fun setSeeMoreUserDetails(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.RECIPIENT_DETAILS, enabled)
    refresh()
  }

  fun setShakeToReport(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.SHAKE_TO_REPORT, enabled)
    refresh()
  }

  fun setShowMediaArchiveStateHint(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.SHOW_ARCHIVE_STATE_HINT, enabled)
    refresh()
  }

  fun setDisableStorageService(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.DISABLE_STORAGE_SERVICE, enabled)
    refresh()
  }

  fun setGv2ForceInvites(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.GV2_FORCE_INVITES, enabled)
    refresh()
  }

  fun setGv2IgnoreP2PChanges(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.GV2_IGNORE_P2P_CHANGES, enabled)
    refresh()
  }

  fun setAllowCensorshipSetting(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.ALLOW_CENSORSHIP_SETTING, enabled)
    refresh()
  }

  fun resetPnpInitializedState() {
    PirtchStore.misc.hasPniInitializedDevices = false
    refresh()
  }

  fun setUseBuiltInEmoji(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.FORCE_BUILT_IN_EMOJI, enabled)
    refresh()
  }

  fun setRemoveSenderKeyMinimum(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.REMOVE_SENDER_KEY_MINIMUM, enabled)
    refresh()
  }

  fun setDelayResends(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.DELAY_RESENDS, enabled)
    refresh()
  }

  fun setInternalGroupCallingServer(server: String?) {
    preferenceDataStore.putString(InternalValues.CALLING_SERVER, server)
    refresh()
  }

  fun setInternalCallingDataMode(dataMode: CallManager.DataMode) {
    preferenceDataStore.putInt(InternalValues.CALLING_DATA_MODE, dataMode.ordinal)
    refresh()
  }

  fun setInternalCallingUseTelecom(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_TELECOM, enabled)
    refresh()
  }

  fun setInternalCallingSetAudioConfig(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_SET_AUDIO_CONFIG, enabled)
    refresh()
  }

  fun setInternalCallingUseOboeAdm(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_OBOE_ADM, enabled)
    refresh()
  }

  fun setInternalCallingUseSoftwareAec(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_SOFTWARE_AEC, enabled)
    refresh()
  }

  fun setInternalCallingUseSoftwareNs(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_SOFTWARE_NS, enabled)
    refresh()
  }

  fun setInternalCallingUseInputLowLatency(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_INPUT_LOW_LATENCY, enabled)
    refresh()
  }

  fun setInternalCallingUseInputVoiceComm(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_INPUT_VOICE_COMM, enabled)
    refresh()
  }

  fun setInternalCallingSetVideoConfig(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_SET_VIDEO_CONFIG, enabled)
    refresh()
  }

  fun setInternalCallingUseHardwareVp9Encode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_HARDWARE_VP9_ENCODE, enabled)
    refresh()
  }

  fun setInternalCallingUseHardwareVp9Decode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_HARDWARE_VP9_DECODE, enabled)
    refresh()
  }

  fun setInternalCallingUseSoftwareVp9Encode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_SOFTWARE_VP9_ENCODE, enabled)
    refresh()
  }

  fun setInternalCallingUseSoftwareVp9Decode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_SOFTWARE_VP9_DECODE, enabled)
    refresh()
  }

  fun setInternalCallingUseHardwareH265Encode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_HARDWARE_H265_ENCODE, enabled)
    refresh()
  }

  fun setInternalCallingUseHardwareH265Decode(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_USE_HARDWARE_H265_DECODE, enabled)
    refresh()
  }

  fun setInternalCallingEnableSvc(enabled: Boolean) {
    preferenceDataStore.putBoolean(InternalValues.CALLING_ENABLE_SVC, enabled)
    refresh()
  }

  fun setInternalCallingStatsIntervalSecs(intervalSecs: Int) {
    preferenceDataStore.putInt(InternalValues.CALLING_STATS_INTERVAL_SECS, intervalSecs)
    refresh()
  }

  fun setInternalCallingMinimumCaptureFps(minimumFps: Int) {
    preferenceDataStore.putInt(InternalValues.CALLING_MINIMUM_CAPTURE_FPS, minimumFps)
    refresh()
  }

  fun setUseConversationItemV2Media(enabled: Boolean) {
    PirtchStore.internal.useConversationItemV2Media = enabled
    refresh()
  }

  fun addSampleReleaseNote(callToAction: String = "action") {
    repository.addSampleReleaseNote(callToAction)
  }

  fun addRemoteDonateMegaphone() {
    repository.addRemoteMegaphone(RemoteMegaphoneRecord.ActionId.DONATE)
  }

  fun addRemoteDonateFriendMegaphone() {
    repository.addRemoteMegaphone(RemoteMegaphoneRecord.ActionId.DONATE_FOR_FRIEND)
  }

  fun enqueueSubscriptionRedemption() {
    repository.enqueueSubscriptionRedemption()
  }

  fun refresh() {
    store.update { getState().copy(emojiVersion = it.emojiVersion, searchQuery = it.searchQuery) }
  }

  fun setSearchQuery(query: String) {
    store.update {
      if (it.searchQuery == query) {
        it
      } else {
        it.copy(searchQuery = query)
      }
    }
  }

  fun filterPreferences(context: Context, items: MappingModelList, query: String): MappingModelList {
    val normalizedQuery = query.trim().lowercase(Locale.getDefault())
    if (normalizedQuery.isBlank()) {
      return items
    }

    val groups = buildSearchGroups(items)
    val filtered = MappingModelList()

    groups.forEach { group ->
      val headerMatches = group.header?.searchableText(context)?.contains(normalizedQuery) == true
      val matchingItems = if (headerMatches) {
        group.items
      } else {
        group.items.filter { it.searchableText(context)?.contains(normalizedQuery) == true }
      }

      if (headerMatches || matchingItems.isNotEmpty()) {
        if (filtered.isNotEmpty() && group.divider != null) {
          filtered.add(group.divider)
        }

        group.header?.let { filtered.add(it) }
        filtered.addAll(matchingItems)
      }
    }

    return filtered
  }

  private fun getState() = InternalSettingsState(
    seeMoreUserDetails = PirtchStore.internal.recipientDetails,
    shakeToReport = PirtchStore.internal.shakeToReport,
    showArchiveStateHint = PirtchStore.internal.showArchiveStateHint,
    gv2forceInvites = PirtchStore.internal.gv2ForceInvites,
    gv2ignoreP2PChanges = PirtchStore.internal.gv2IgnoreP2PChanges,
    allowCensorshipSetting = PirtchStore.internal.allowChangingCensorshipSetting,
    callingServer = PirtchStore.internal.groupCallingServer,
    callingDataMode = PirtchStore.internal.callingDataMode,
    callingUseTelecom = PirtchStore.internal.callingUseTelecom,
    callingSetAudioConfig = PirtchStore.internal.callingSetAudioConfig,
    callingUseOboeAdm = PirtchStore.internal.callingUseOboeAdm,
    callingUseSoftwareAec = PirtchStore.internal.callingUseSoftwareAec,
    callingUseSoftwareNs = PirtchStore.internal.callingUseSoftwareNs,
    callingUseInputLowLatency = PirtchStore.internal.callingUseInputLowLatency,
    callingUseInputVoiceComm = PirtchStore.internal.callingUseInputVoiceComm,
    callingSetVideoConfig = PirtchStore.internal.callingSetVideoConfig,
    callingUseHardwareVp9Encode = PirtchStore.internal.callingUseHardwareVp9Encode,
    callingUseHardwareVp9Decode = PirtchStore.internal.callingUseHardwareVp9Decode,
    callingUseSoftwareVp9Encode = PirtchStore.internal.callingUseSoftwareVp9Encode,
    callingUseSoftwareVp9Decode = PirtchStore.internal.callingUseSoftwareVp9Decode,
    callingUseHardwareH265Encode = PirtchStore.internal.callingUseHardwareH265Encode,
    callingUseHardwareH265Decode = PirtchStore.internal.callingUseHardwareH265Decode,
    callingEnableSvc = PirtchStore.internal.callingEnableSvc,
    callingStatsIntervalSecs = PirtchStore.internal.callingStatsIntervalSecs,
    callingMinimumCaptureFps = PirtchStore.internal.callingMinimumCaptureFps,
    useBuiltInEmojiSet = PirtchStore.internal.forceBuiltInEmoji,
    emojiVersion = null,
    removeSenderKeyMinimium = PirtchStore.internal.removeSenderKeyMinimum,
    delayResends = PirtchStore.internal.delayResends,
    disableStorageService = PirtchStore.internal.storageServiceDisabled,
    canClearOnboardingState = PirtchStore.story.hasDownloadedOnboardingStory && Stories.isFeatureEnabled(),
    pnpInitialized = PirtchStore.misc.hasPniInitializedDevices,
    useConversationItemV2ForMedia = PirtchStore.internal.useConversationItemV2Media,
    hasPendingOneTimeDonation = PirtchStore.inAppPayments.getPendingOneTimeDonation() != null,
    disableInternalUser = RemoteConfig.internalUserDisabled
  )

  fun onClearOnboardingState() {
    PirtchStore.story.hasDownloadedOnboardingStory = false
    PirtchStore.story.userHasViewedOnboardingStory = false
    Stories.onStorySettingsChanged(Recipient.self().id)
    refresh()
    StoryOnboardingDownloadJob.enqueueIfNeeded()
  }

  fun setDisableInternalUser(disabled: Boolean) {
    RemoteConfig.internalUserDisabled = disabled
    refresh()
  }

  private fun buildSearchGroups(items: MappingModelList): List<SearchGroup> {
    val groups = mutableListOf<SearchGroup>()
    var divider: DividerPreference? = null
    var header: SectionHeaderPreference? = null
    var groupItems = mutableListOf<MappingModel<*>>()

    fun flush() {
      if (header != null || groupItems.isNotEmpty()) {
        groups.add(SearchGroup(divider, header, groupItems))
      }

      divider = null
      header = null
      groupItems = mutableListOf()
    }

    items.forEach { item ->
      when (item) {
        is DividerPreference -> {
          flush()
          divider = item
        }
        is SectionHeaderPreference -> {
          flush()
          header = item
        }
        else -> groupItems.add(item)
      }
    }

    flush()

    return groups
  }

  private fun MappingModel<*>.searchableText(context: Context): String? {
    return if (this is PreferenceModel<*>) {
      listOfNotNull(title, summary)
        .joinToString(separator = " ") { it.resolve(context).toString() }
        .lowercase(Locale.getDefault())
    } else {
      null
    }
  }

  private data class SearchGroup(
    val divider: DividerPreference?,
    val header: SectionHeaderPreference?,
    val items: List<MappingModel<*>>
  )

  class Factory(private val repository: InternalSettingsRepository) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return requireNotNull(modelClass.cast(InternalSettingsViewModel(repository)))
    }
  }
}
