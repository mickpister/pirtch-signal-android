package org.thoughtcrime.securesms.stories.settings.privacy

import org.pirtch.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.stories.settings.my.MyStoryPrivacyState

data class ChooseInitialMyStoryMembershipState(
  val recipientId: RecipientId? = null,
  val privacyState: MyStoryPrivacyState = MyStoryPrivacyState(),
  val allPirtchConnectionsCount: Int = 0,
  val hasUserPerformedManualSelection: Boolean = false
)
