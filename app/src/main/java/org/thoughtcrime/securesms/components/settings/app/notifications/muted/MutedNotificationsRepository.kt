/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.notifications.muted

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.pirtch.appsettings.mutednotifications.MutedNotificationsState
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.database.RecipientTable.NotificationSetting
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper

/**
 * All of the storage access behind [MutedNotificationsViewModel]. A null recipient means the defaults for every muted
 * chat, which are kept in [PirtchStore] and synced; a recipient means that one chat's own settings.
 */
object MutedNotificationsRepository {

  /** Emits the settings whenever they may have changed, which for the defaults is whenever the local user's recipient does. */
  fun observeSettings(recipientId: RecipientId?): Flow<MutedNotificationsState> {
    return Recipient.observable(recipientId ?: Recipient.self().id).asFlow().map { recipient ->
      if (recipientId == null) {
        getDefaultSettings()
      } else {
        MutedNotificationsState(
          isGlobal = false,
          allowCalls = recipient.callNotificationSetting == NotificationSetting.ALWAYS_NOTIFY,
          showMentions = recipient.isPushV2Group,
          allowMentions = recipient.mentionSetting == NotificationSetting.ALWAYS_NOTIFY,
          showReplies = recipient.isPushV2Group,
          allowReplies = recipient.replyNotificationSetting == NotificationSetting.ALWAYS_NOTIFY
        )
      }
    }
  }

  /** The defaults for every muted chat, read straight out of [PirtchStore] so that they can be shown immediately. */
  fun getDefaultSettings(): MutedNotificationsState {
    return MutedNotificationsState(
      isGlobal = true,
      allowCalls = PirtchStore.settings.allowCallsWhileMuted,
      showMentions = true,
      allowMentions = PirtchStore.settings.allowMentionsWhileMuted,
      showReplies = true,
      allowReplies = PirtchStore.settings.allowRepliesWhileMuted
    )
  }

  suspend fun setAllowCalls(recipientId: RecipientId?, allow: Boolean) {
    if (recipientId == null) {
      PirtchStore.settings.allowCallsWhileMuted = allow
      markSelfNeedsSync()
    } else {
      withContext(PirtchDispatchers.Default) {
        PirtchDatabase.recipients.setCallNotificationSetting(recipientId, allow.toNotificationSetting())
      }
    }
  }

  suspend fun setAllowMentions(recipientId: RecipientId?, allow: Boolean) {
    if (recipientId == null) {
      PirtchStore.settings.allowMentionsWhileMuted = allow
      markSelfNeedsSync()
    } else {
      withContext(PirtchDispatchers.Default) {
        PirtchDatabase.recipients.setMentionSetting(recipientId, allow.toNotificationSetting())
      }
    }
  }

  suspend fun setAllowReplies(recipientId: RecipientId?, allow: Boolean) {
    if (recipientId == null) {
      PirtchStore.settings.allowRepliesWhileMuted = allow
      markSelfNeedsSync()
    } else {
      withContext(PirtchDispatchers.Default) {
        PirtchDatabase.recipients.setReplyNotificationSetting(recipientId, allow.toNotificationSetting())
      }
    }
  }

  private suspend fun markSelfNeedsSync() {
    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
    }
  }

  private fun Boolean.toNotificationSetting(): NotificationSetting {
    return if (this) NotificationSetting.ALWAYS_NOTIFY else NotificationSetting.DO_NOT_NOTIFY
  }
}
