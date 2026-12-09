package org.thoughtcrime.securesms.stories.archive

import org.pirtch.paging.PagedDataSource
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.MmsMessageRecord
import org.thoughtcrime.securesms.database.model.StoryType
import org.thoughtcrime.securesms.database.withAttachments
import org.thoughtcrime.securesms.keyvalue.PirtchStore

class StoryArchivePagedDataSource(
  private val sortNewest: Boolean
) : PagedDataSource<Long, ArchivedStoryItem> {

  private val includeActive = PirtchStore.story.isArchiveEnabled

  override fun size(): Int {
    return PirtchDatabase.messages.getArchiveScreenStoriesCount(includeActive)
  }

  override fun load(start: Int, length: Int, totalSize: Int, cancellationSignal: PagedDataSource.CancellationSignal): List<ArchivedStoryItem> {
    val rawRecords = PirtchDatabase.messages.getArchiveScreenStoriesPage(includeActive, sortNewest, start, length).use { reader ->
      reader.mapNotNull { record ->
        if (cancellationSignal.isCanceled) return@use emptyList()
        record
      }
    }

    return rawRecords.withAttachments().map { record ->
      val mmsRecord = record as? MmsMessageRecord
      ArchivedStoryItem(
        messageId = record.id,
        dateSent = record.dateSent,
        thumbnailUri = mmsRecord?.slideDeck?.thumbnailSlide?.uri,
        blurHash = mmsRecord?.slideDeck?.thumbnailSlide?.placeholderBlur,
        storyType = mmsRecord?.storyType ?: StoryType.NONE,
        body = record.body
      )
    }
  }

  override fun load(key: Long): ArchivedStoryItem? {
    val record = PirtchDatabase.messages.getMessageRecordOrNull(key) ?: return null
    val mmsRecord = record.withAttachments() as? MmsMessageRecord
    return ArchivedStoryItem(
      messageId = record.id,
      dateSent = record.dateSent,
      thumbnailUri = mmsRecord?.slideDeck?.thumbnailSlide?.uri,
      blurHash = mmsRecord?.slideDeck?.thumbnailSlide?.placeholderBlur,
      storyType = mmsRecord?.storyType ?: StoryType.NONE,
      body = record.body
    )
  }

  override fun getKey(data: ArchivedStoryItem): Long {
    return data.messageId
  }
}
