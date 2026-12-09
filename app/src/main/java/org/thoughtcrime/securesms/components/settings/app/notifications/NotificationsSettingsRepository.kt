/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.notifications

import android.media.Ringtone
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.pirtch.appsettings.notifications.CallNotificationsState
import org.pirtch.appsettings.notifications.MessageNotificationsState
import org.pirtch.appsettings.notifications.NotificationsSettingsState
import org.pirtch.appsettings.notifications.SoundSummary
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.notifications.DeviceSpecificNotificationConfig
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.notifications.SlowNotificationHeuristics
import org.thoughtcrime.securesms.preferences.widgets.NotificationPrivacyPreference
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.util.RingtoneUtil

/**
 * All of the storage and platform access behind [NotificationsSettingsViewModel].
 */
object NotificationsSettingsRepository {

  private val TAG = Log.tag(NotificationsSettingsRepository::class)

  /** Looking a sound's name up queries the media store, so each sound is only looked up once. */
  private val soundSummaries = mutableMapOf<Uri, SoundSummary>()

  /** Emits whenever the local user's recipient changes, such as when settings sync in from another device. */
  fun observeSelfChanges(): Flow<Unit> {
    return Recipient.self().live().observable().asFlow().map { }
  }

  /** Copies the sound and vibration the message notification channel currently has, which may have been changed in the system's settings. */
  fun syncFromNotificationChannel() {
    if (NotificationChannels.supported()) {
      PirtchStore.settings.messageNotificationSound = NotificationChannels.getInstance().messageRingtone
      PirtchStore.settings.isMessageVibrateEnabled = NotificationChannels.getInstance().messageVibrate
    }
  }

  /**
   * Reads the current settings into [currentState], keeping its dialog, snackbar and troubleshooting flag, which aren't
   * stored settings.
   */
  fun getState(currentState: NotificationsSettingsState): NotificationsSettingsState {
    val canEnableNotifications = canEnableNotifications()

    return currentState.copy(
      messageNotificationsState = MessageNotificationsState(
        notificationsEnabled = PirtchStore.settings.isMessageNotificationsEnabled && canEnableNotifications,
        canEnableNotifications = canEnableNotifications,
        sound = getSoundSummary(PirtchStore.settings.messageNotificationSound),
        vibrateEnabled = PirtchStore.settings.isMessageVibrateEnabled,
        ledColor = PirtchStore.settings.messageLedColor,
        ledBlink = PirtchStore.settings.messageLedBlinkPattern,
        inChatSoundsEnabled = PirtchStore.settings.isMessageNotificationsInChatSoundsEnabled,
        repeatAlerts = PirtchStore.settings.messageNotificationsRepeatAlerts,
        messagePrivacy = PirtchStore.settings.messageNotificationsPrivacy.toString(),
        priority = PirtchStore.settings.messageNotificationPriority,
        troubleshootNotifications = currentState.messageNotificationsState.troubleshootNotifications,
        reactionNotificationEnabled = PirtchStore.settings.reactionNotifications,
        unreadReminderEnabled = PirtchStore.settings.unreadReminderEnabled,
        allowCallsWhileMuted = PirtchStore.settings.allowCallsWhileMuted,
        allowMentionsWhileMuted = PirtchStore.settings.allowMentionsWhileMuted,
        allowRepliesWhileMuted = PirtchStore.settings.allowRepliesWhileMuted
      ),
      callNotificationsState = CallNotificationsState(
        notificationsEnabled = PirtchStore.settings.isCallNotificationsEnabled && canEnableNotifications,
        canEnableNotifications = canEnableNotifications,
        ringtone = getSoundSummary(PirtchStore.settings.callRingtone),
        vibrateEnabled = PirtchStore.settings.isCallVibrateEnabled
      ),
      notifyWhenContactJoinsPirtch = PirtchStore.settings.isNotifyWhenContactJoinsPirtch
    )
  }

  /** Whether notifications look delayed enough to offer troubleshooting. Slow to work out, and not thread-safe. */
  suspend fun isTroubleshootingRecommended(): Boolean {
    return withContext(PirtchDispatchers.Default) {
      (SlowNotificationHeuristics.isBatteryOptimizationsOn() && SlowNotificationHeuristics.isHavingDelayedNotifications()) ||
        SlowNotificationHeuristics.getDeviceSpecificShowCondition() == DeviceSpecificNotificationConfig.ShowCondition.ALWAYS
    }
  }

  fun setMessageNotificationsEnabled(enabled: Boolean) {
    PirtchStore.settings.isMessageNotificationsEnabled = enabled
  }

  fun setMessageNotificationsSound(sound: Uri?) {
    val messageSound = sound ?: Uri.EMPTY
    PirtchStore.settings.messageNotificationSound = messageSound
    NotificationChannels.getInstance().updateMessageRingtone(messageSound)
  }

  fun setMessageNotificationVibration(enabled: Boolean) {
    PirtchStore.settings.isMessageVibrateEnabled = enabled
    NotificationChannels.getInstance().updateMessageVibrate(enabled)
  }

  fun setMessageNotificationLedColor(color: String) {
    PirtchStore.settings.messageLedColor = color
    NotificationChannels.getInstance().updateMessagesLedColor(color)
  }

  fun setMessageNotificationLedBlink(blink: String) {
    PirtchStore.settings.messageLedBlinkPattern = blink
  }

  fun setMessageNotificationInChatSoundsEnabled(enabled: Boolean) {
    PirtchStore.settings.isMessageNotificationsInChatSoundsEnabled = enabled
  }

  fun setMessageRepeatAlerts(repeats: Int) {
    PirtchStore.settings.messageNotificationsRepeatAlerts = repeats
  }

  fun setMessageNotificationPrivacy(preference: String) {
    PirtchStore.settings.messageNotificationsPrivacy = NotificationPrivacyPreference(preference)
  }

  fun setMessageNotificationPriority(priority: Int) {
    PirtchStore.settings.messageNotificationPriority = priority
  }

  fun setCallNotificationsEnabled(enabled: Boolean) {
    PirtchStore.settings.isCallNotificationsEnabled = enabled
  }

  fun setCallRingtone(ringtone: Uri?) {
    PirtchStore.settings.callRingtone = ringtone ?: Uri.EMPTY
  }

  fun setCallVibrateEnabled(enabled: Boolean) {
    PirtchStore.settings.isCallVibrateEnabled = enabled
  }

  suspend fun setNotifyWhenContactJoinsPirtch(enabled: Boolean) {
    PirtchStore.settings.isNotifyWhenContactJoinsPirtch = enabled
    markSelfNeedsSync()
  }

  suspend fun setReactionNotificationsEnabled(enabled: Boolean) {
    PirtchStore.settings.reactionNotifications = enabled
    markSelfNeedsSync()
  }

  suspend fun setUnreadReminderEnabled(enabled: Boolean) {
    PirtchStore.settings.unreadReminderEnabled = enabled
    markSelfNeedsSync()
  }

  /** Puts every notification setting back to its default, including each chat's own notification settings. */
  suspend fun resetSettings() {
    Log.i(TAG, "Resetting all notifications.")
    setMessageNotificationsSound(Settings.System.DEFAULT_NOTIFICATION_URI)
    PirtchStore.settings.isMessageNotificationsInChatSoundsEnabled = true
    PirtchStore.settings.messageNotificationsPrivacy = NotificationPrivacyPreference("all")
    PirtchStore.settings.allowCallsWhileMuted = false
    PirtchStore.settings.allowMentionsWhileMuted = true
    PirtchStore.settings.allowRepliesWhileMuted = true
    PirtchStore.settings.reactionNotifications = true
    PirtchStore.settings.unreadReminderEnabled = true
    PirtchStore.settings.isNotifyWhenContactJoinsPirtch = false
    PirtchStore.settings.messageNotificationsRepeatAlerts = 0

    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.resetAllChatNotificationSettings()
    }

    markSelfNeedsSync()
  }

  private suspend fun markSelfNeedsSync() {
    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
    }
  }

  private fun getSoundSummary(uri: Uri): SoundSummary {
    return synchronized(soundSummaries) {
      soundSummaries.getOrPut(uri) { lookUpSoundSummary(uri) }
    }
  }

  private fun lookUpSoundSummary(uri: Uri): SoundSummary {
    if (uri.toString().isBlank()) {
      return SoundSummary.Silent
    }

    val context = AppDependencies.application
    val tone: Ringtone = RingtoneUtil.getRingtone(context, uri) ?: return SoundSummary.Default

    return try {
      tone.getTitle(context)?.let { SoundSummary.Named(it) } ?: SoundSummary.Unknown
    } catch (e: SecurityException) {
      Log.w(TAG, "Unable to get title for ringtone", e)
      SoundSummary.Unknown
    }
  }

  private fun canEnableNotifications(): Boolean {
    val areNotificationsDisabledBySystem = Build.VERSION.SDK_INT >= 26 &&
      (
        !NotificationChannels.getInstance().isMessageChannelEnabled ||
          !NotificationChannels.getInstance().isMessagesChannelGroupEnabled ||
          !NotificationChannels.getInstance().areNotificationsEnabled()
        )

    return !areNotificationsDisabledBySystem
  }
}
