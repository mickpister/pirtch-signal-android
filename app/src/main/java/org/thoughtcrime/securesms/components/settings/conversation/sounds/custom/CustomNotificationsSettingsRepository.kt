package org.thoughtcrime.securesms.components.settings.conversation.sounds.custom

import android.net.Uri
import androidx.annotation.WorkerThread
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.notifications.NotificationChannels
import org.thoughtcrime.securesms.recipients.Recipient

/**
 * All of the storage and notification channel access behind [CustomNotificationsSettingsViewModel].
 *
 * Channels and the recipient rows that point at them have to stay in sync, so every write here runs one at a time.
 */
object CustomNotificationsSettingsRepository {

  private val mutex = Mutex()

  suspend fun ensureCustomChannelConsistency(recipientId: RecipientId) = serialized {
    if (NotificationChannels.supported()) {
      NotificationChannels.getInstance().ensureCustomChannelConsistency()

      val recipient = Recipient.resolved(recipientId)
      val database = PirtchDatabase.recipients
      if (recipient.notificationChannel != null) {
        val ringtoneUri: Uri? = NotificationChannels.getInstance().getMessageRingtone(recipient)
        database.setMessageRingtone(recipient.id, if (ringtoneUri == Uri.EMPTY) null else ringtoneUri)
        database.setMessageVibrate(recipient.id, RecipientTable.VibrateState.fromBoolean(NotificationChannels.getInstance().getMessageVibrate(recipient)))
      }
    }
  }

  suspend fun setHasCustomNotifications(recipientId: RecipientId, hasCustomNotifications: Boolean) = serialized {
    if (hasCustomNotifications) {
      createCustomNotificationChannel(recipientId)
    } else {
      deleteCustomNotificationChannel(recipientId)
    }
  }

  suspend fun setMessageVibrate(recipientId: RecipientId, vibrateState: RecipientTable.VibrateState) = serialized {
    val recipient: Recipient = Recipient.resolved(recipientId)

    PirtchDatabase.recipients.setMessageVibrate(recipient.id, vibrateState)
    NotificationChannels.getInstance().updateMessageVibrate(recipient, vibrateState)
  }

  suspend fun setCallingVibrate(recipientId: RecipientId, vibrateState: RecipientTable.VibrateState) = serialized {
    PirtchDatabase.recipients.setCallVibrate(recipientId, vibrateState)
  }

  suspend fun setMessageSound(recipientId: RecipientId, sound: Uri?) = serialized {
    val recipient: Recipient = Recipient.resolved(recipientId)
    val defaultValue = PirtchStore.settings.messageNotificationSound
    val newValue: Uri? = if (defaultValue == sound) null else sound ?: Uri.EMPTY

    PirtchDatabase.recipients.setMessageRingtone(recipient.id, newValue)
    NotificationChannels.getInstance().updateMessageRingtone(recipient, newValue)
  }

  suspend fun setCallSound(recipientId: RecipientId, sound: Uri?) = serialized {
    val defaultValue = PirtchStore.settings.callRingtone
    val newValue: Uri? = if (defaultValue == sound) null else sound ?: Uri.EMPTY

    PirtchDatabase.recipients.setCallRingtone(recipientId, newValue)
  }

  private suspend fun <T> serialized(block: () -> T): T {
    return mutex.withLock {
      withContext(PirtchDispatchers.Default) {
        block()
      }
    }
  }

  @WorkerThread
  private fun createCustomNotificationChannel(recipientId: RecipientId) {
    val recipient: Recipient = Recipient.resolved(recipientId)
    val channelId = NotificationChannels.getInstance().createChannelFor(recipient)
    PirtchDatabase.recipients.setNotificationChannel(recipient.id, channelId)
  }

  @WorkerThread
  private fun deleteCustomNotificationChannel(recipientId: RecipientId) {
    val recipient: Recipient = Recipient.resolved(recipientId)
    PirtchDatabase.recipients.setNotificationChannel(recipient.id, null)
    NotificationChannels.getInstance().deleteChannelFor(recipient)
  }
}
