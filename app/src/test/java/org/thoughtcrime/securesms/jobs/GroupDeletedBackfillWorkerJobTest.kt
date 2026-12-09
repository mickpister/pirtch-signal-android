package org.thoughtcrime.securesms.jobs

import android.app.Application
import io.mockk.every
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.models.recipients.RecipientId
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.database.DraftTable.Draft
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.MessageId
import org.thoughtcrime.securesms.database.model.ReactionRecord
import org.thoughtcrime.securesms.testutil.RecipientTestRule

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class GroupDeletedBackfillWorkerJobTest {

  @get:Rule
  val recipients = RecipientTestRule()

  @Test
  fun run_clearsLeftGroupWithNoActiveThread() {
    val left = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.threads.getOrCreateThreadIdFor(left.recipientId, isGroup = true)
    PirtchDatabase.groups.setMember(left.groupId, false)

    GroupDeletedBackfillWorkerJob().run()

    assertFalse(PirtchDatabase.groups.getGroup(left.groupId).isPresent)
  }

  @Test
  fun run_clearsTerminatedGroupWithNoActiveThread() {
    val terminated = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.groups.setTerminatedBy(terminated.groupId, recipients.self)

    GroupDeletedBackfillWorkerJob().run()

    assertFalse(PirtchDatabase.groups.getGroup(terminated.groupId).isPresent)
  }

  @Test
  fun run_leavesActiveGroupUntouched() {
    val active = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.threads.getOrCreateThreadIdFor(active.recipientId, isGroup = true)

    GroupDeletedBackfillWorkerJob().run()

    val activeGroup = PirtchDatabase.groups.getGroup(active.groupId)
    assertTrue(activeGroup.isPresent)
    assertTrue(activeGroup.get().isActive)
  }

  @Test
  fun run_leavesLeftGroupWithActiveThreadUntouched() {
    val group = recipients.createGroup(recipients.createRecipient(""))
    val threadId = PirtchDatabase.threads.getOrCreateThreadIdFor(group.recipientId, isGroup = true)
    PirtchDatabase.threads.markAsActiveEarly(threadId)
    PirtchDatabase.groups.setMember(group.groupId, false)

    GroupDeletedBackfillWorkerJob().run()

    val groupRecord = PirtchDatabase.groups.getGroup(group.groupId)
    assertTrue(groupRecord.isPresent)
    assertTrue(groupRecord.get().hasV2GroupProperties)
  }

  @Test
  fun run_triggersRecipientIdDatabaseReferenceCascade_forClearedGroupsRecipientOnly() {
    val clearedGroup = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.groups.setMember(clearedGroup.groupId, false)

    val keptGroup = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.groups.setMember(keptGroup.groupId, true)

    insertReaction(clearedGroup.recipientId)
    insertReaction(keptGroup.recipientId)

    GroupDeletedBackfillWorkerJob().run()

    assertFalse(PirtchDatabase.reactions.hasReactions(MessageId(clearedGroup.recipientId.toLong())))
    assertTrue(PirtchDatabase.reactions.hasReactions(MessageId(keptGroup.recipientId.toLong())))
  }

  @Test
  fun run_triggersThreadIdDatabaseReferenceCascade_forClearedGroupsThreadOnly() {
    val cleared = recipients.createGroup(recipients.createRecipient(""))
    val clearedThreadId = PirtchDatabase.threads.getOrCreateThreadIdFor(cleared.recipientId, isGroup = true)
    PirtchDatabase.groups.setMember(cleared.groupId, false)

    val keepRecipientId = recipients.createGroup(recipients.createRecipient(""))
    val keepThreadId = PirtchDatabase.threads.getOrCreateThreadIdFor(keepRecipientId.recipientId, isGroup = true)

    PirtchDatabase.drafts.replaceDrafts(clearedThreadId, listOf(Draft(type = Draft.TEXT, value = "text")))
    PirtchDatabase.drafts.replaceDrafts(keepThreadId, listOf(Draft(type = Draft.TEXT, value = "text")))

    GroupDeletedBackfillWorkerJob().run()

    assertEquals(0, PirtchDatabase.drafts.getDrafts(clearedThreadId).count())
    assertEquals(1, PirtchDatabase.drafts.getDrafts(keepThreadId).count())
  }

  @Test
  fun run_keepsStubForMultiDeviceLeftGroup() {
    val group = recipients.createGroup(recipients.createRecipient(""))
    PirtchDatabase.groups.setMember(group.groupId, false)

    every { recipients.pirtchStore.account.isMultiDevice } returns true

    GroupDeletedBackfillWorkerJob().run()

    val record = PirtchDatabase.groups.getGroup(group.groupId)
    assertTrue(record.isPresent)
    assertFalse(record.get().hasV2GroupProperties)
  }

  private fun insertReaction(id: RecipientId) {
    PirtchDatabase.reactions.addReaction(MessageId(id.toLong()), ReactionRecord(emoji = "👍", author = id, dateSent = 1L, dateReceived = 1L))
  }
}
