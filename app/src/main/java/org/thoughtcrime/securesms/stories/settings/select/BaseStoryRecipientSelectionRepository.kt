package org.thoughtcrime.securesms.stories.settings.select

import kotlinx.coroutines.withContext
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.CursorUtil
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.database.model.DistributionListId
import org.thoughtcrime.securesms.database.model.DistributionListRecord
import org.thoughtcrime.securesms.stories.Stories

object BaseStoryRecipientSelectionRepository {

  suspend fun getRecord(distributionListId: DistributionListId): DistributionListRecord = withContext(PirtchDispatchers.Default) {
    PirtchDatabase.distributionLists.getList(distributionListId) ?: error("Record does not exist.")
  }

  suspend fun updateDistributionListMembership(distributionListRecord: DistributionListRecord, recipients: Set<RecipientId>) {
    withContext(PirtchDispatchers.Default) {
      val currentRecipients = PirtchDatabase.distributionLists.getRawMembers(distributionListRecord.id, distributionListRecord.privacyMode).toSet()
      val oldNotNew = currentRecipients - recipients
      val newNotOld = recipients - currentRecipients

      oldNotNew.forEach {
        PirtchDatabase.distributionLists.removeMemberFromList(distributionListRecord.id, distributionListRecord.privacyMode, it)
      }

      newNotOld.forEach {
        PirtchDatabase.distributionLists.addMemberToList(distributionListRecord.id, distributionListRecord.privacyMode, it)
      }

      Stories.onStorySettingsChanged(distributionListRecord.id)
    }
  }

  suspend fun getAllPirtchContacts(): Set<RecipientId> = withContext(PirtchDispatchers.Default) {
    PirtchDatabase.recipients.getPirtchContacts(RecipientTable.IncludeSelfMode.Exclude).use {
      val recipientSet = mutableSetOf<RecipientId>()
      while (it.moveToNext()) {
        recipientSet.add(RecipientId.from(CursorUtil.requireLong(it, RecipientTable.ID)))
      }

      recipientSet
    }
  }
}
