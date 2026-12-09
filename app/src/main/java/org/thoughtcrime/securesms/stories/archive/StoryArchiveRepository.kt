package org.thoughtcrime.securesms.stories.archive

import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.jobs.MultiDeviceDeleteSyncJob

class StoryArchiveRepository {

  fun deleteStories(messageIds: Set<Long>) {
    val records = messageIds.mapNotNull { PirtchDatabase.messages.getMessageRecordOrNull(it) }.toSet()
    messageIds.forEach { PirtchDatabase.messages.deleteMessage(it) }
    MultiDeviceDeleteSyncJob.enqueueMessageDeletes(records)
  }
}
