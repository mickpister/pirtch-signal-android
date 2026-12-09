package org.thoughtcrime.securesms.main

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.reactive.asFlow
import org.pirtch.core.util.throttleLatest
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RxDatabaseObserver
import org.thoughtcrime.securesms.recipients.Recipient
import kotlin.time.Duration.Companion.milliseconds

object MainNavigationRepository {

  private val THROTTLE_INTERVAL = 500.milliseconds

  fun getNumberOfUnreadMessages(): Flow<Long> {
    return onConversationListChanged { PirtchDatabase.threads.getUnreadMessageCount() }
  }

  fun getNumberOfUnseenStories(): Flow<Long> {
    return onConversationListChanged {
      PirtchDatabase
        .messages
        .getUnreadStoryThreadRecipientIds()
        .map { Recipient.resolved(it) }
        .filterNot { it.shouldHideStory }
        .size
        .toLong()
    }
  }

  fun getHasFailedOutgoingStories(): Flow<Boolean> {
    return onConversationListChanged { PirtchDatabase.messages.hasFailedOutgoingStory() }
  }

  fun getNumberOfUnseenCalls(): Flow<Long> {
    return onConversationListChanged { PirtchDatabase.calls.getUnreadMissedCallCount() }
  }

  private fun <T> onConversationListChanged(query: () -> T): Flow<T> {
    return RxDatabaseObserver.conversationList
      .asFlow()
      .throttleLatest(THROTTLE_INTERVAL)
      .map { query() }
      .flowOn(Dispatchers.Default)
  }
}
