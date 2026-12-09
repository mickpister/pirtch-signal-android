package org.thoughtcrime.securesms.stories.settings.my

import androidx.annotation.WorkerThread
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.rx3.asFlow
import kotlinx.coroutines.withContext
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.DistributionListId
import org.thoughtcrime.securesms.database.model.DistributionListPrivacyData
import org.thoughtcrime.securesms.database.model.DistributionListPrivacyMode
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.stories.Stories
import org.thoughtcrime.securesms.stories.settings.privacy.ChooseInitialMyStoryMembershipState

class MyStorySettingsRepository {

  fun observeChooseInitialPrivacy(): Flow<ChooseInitialMyStoryMembershipState> {
    return flow {
      val recipientId = PirtchDatabase.distributionLists.getRecipientId(DistributionListId.MY_STORY)!!
      val allPirtchConnectionsCount = readAllPirtchConnectionsCount()

      emitAll(
        Recipient.observable(recipientId).asFlow().map {
          ChooseInitialMyStoryMembershipState(recipientId = recipientId, privacyState = readStoryPrivacyState(), allPirtchConnectionsCount = allPirtchConnectionsCount)
        }
      )
    }.flowOn(PirtchDispatchers.Default)
  }

  suspend fun getPrivacyState(): MyStoryPrivacyState = withContext(PirtchDispatchers.Default) {
    readStoryPrivacyState()
  }

  suspend fun getRepliesAndReactionsEnabled(): Boolean = withContext(PirtchDispatchers.Default) {
    PirtchDatabase.distributionLists.getStoryType(DistributionListId.MY_STORY).isStoryWithReplies
  }

  suspend fun getAllPirtchConnectionsCount(): Int = withContext(PirtchDispatchers.Default) {
    readAllPirtchConnectionsCount()
  }

  suspend fun setMyStoryPrivacyMode(privacyMode: DistributionListPrivacyMode) = withContext(PirtchDispatchers.Default) {
    PirtchDatabase.distributionLists.setPrivacyMode(DistributionListId.MY_STORY, privacyMode)
    Stories.onStorySettingsChanged(DistributionListId.MY_STORY)
  }

  suspend fun setRepliesAndReactionsEnabled(repliesAndReactionsEnabled: Boolean) = withContext(PirtchDispatchers.Default) {
    PirtchDatabase.distributionLists.setAllowsReplies(DistributionListId.MY_STORY, repliesAndReactionsEnabled)
    Stories.onStorySettingsChanged(DistributionListId.MY_STORY)
  }

  suspend fun notifyStorySettingsChanged() = withContext(PirtchDispatchers.Default) {
    Stories.onStorySettingsChanged(Recipient.self().id)
  }

  fun hasUserPerformedManualSelection(): Boolean {
    return PirtchStore.story.userHasBeenNotifiedAboutStories
  }

  fun markUserPerformedManualSelection() {
    PirtchStore.story.userHasBeenNotifiedAboutStories = true
  }

  @WorkerThread
  private fun readAllPirtchConnectionsCount(): Int {
    return PirtchDatabase.recipients.getPirtchContactsCount(RecipientTable.IncludeSelfMode.Exclude)
  }

  @WorkerThread
  private fun readStoryPrivacyState(): MyStoryPrivacyState {
    val privacyData: DistributionListPrivacyData = PirtchDatabase.distributionLists.getPrivacyData(DistributionListId.MY_STORY)

    return MyStoryPrivacyState(
      privacyMode = privacyData.privacyMode,
      connectionCount = privacyData.memberCount
    )
  }
}
