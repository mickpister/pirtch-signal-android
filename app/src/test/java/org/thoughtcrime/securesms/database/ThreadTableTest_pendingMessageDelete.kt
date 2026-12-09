/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import android.app.Application
import assertk.assertThat
import assertk.assertions.containsExactlyInAnyOrder
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.testutil.RecipientTestRule

@Suppress("ClassName")
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class ThreadTableTest_pendingMessageDelete {

  @get:Rule
  val recipients = RecipientTestRule()

  private var threadId: Long = 0

  @Before
  fun setUp() {
    threadId = PirtchDatabase.threads.getOrCreateThreadIdFor(recipients.createRecipient("Alice"), false)
  }

  @Test
  fun `a new thread has no pending message delete`() {
    assertThat(PirtchDatabase.threads.getPendingMessageDelete(threadId)).isEqualTo(0L)
    assertThat(PirtchDatabase.threads.getThreadIdsWithPendingMessageDeletes()).isEmpty()
  }

  @Test
  fun `setting a pending message delete only moves it forward`() {
    PirtchDatabase.threads.setPendingMessageDelete(threadId, 200)
    PirtchDatabase.threads.setPendingMessageDelete(threadId, 100)

    assertThat(PirtchDatabase.threads.getPendingMessageDelete(threadId)).isEqualTo(200L)

    PirtchDatabase.threads.setPendingMessageDelete(threadId, 300)

    assertThat(PirtchDatabase.threads.getPendingMessageDelete(threadId)).isEqualTo(300L)
  }

  @Test
  fun `clearing with the current value clears it`() {
    PirtchDatabase.threads.setPendingMessageDelete(threadId, 200)

    assertThat(PirtchDatabase.threads.clearPendingMessageDelete(threadId, 200)).isTrue()
    assertThat(PirtchDatabase.threads.getPendingMessageDelete(threadId)).isEqualTo(0L)
  }

  @Test
  fun `clearing with a stale value keeps the newer pending delete`() {
    PirtchDatabase.threads.setPendingMessageDelete(threadId, 200)
    PirtchDatabase.threads.setPendingMessageDelete(threadId, 300)

    assertThat(PirtchDatabase.threads.clearPendingMessageDelete(threadId, 200)).isFalse()
    assertThat(PirtchDatabase.threads.getPendingMessageDelete(threadId)).isEqualTo(300L)
  }

  @Test
  fun `only threads with a pending message delete are returned`() {
    val otherThreadId = PirtchDatabase.threads.getOrCreateThreadIdFor(recipients.createRecipient("Bob"), false)
    PirtchDatabase.threads.getOrCreateThreadIdFor(recipients.createRecipient("Carol"), false)

    PirtchDatabase.threads.setPendingMessageDelete(threadId, 200)
    PirtchDatabase.threads.setPendingMessageDelete(otherThreadId, 300)

    assertThat(PirtchDatabase.threads.getThreadIdsWithPendingMessageDeletes()).containsExactlyInAnyOrder(threadId, otherThreadId)
  }
}
