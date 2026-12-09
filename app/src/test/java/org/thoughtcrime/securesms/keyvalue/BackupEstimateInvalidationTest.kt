/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.keyvalue

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.testutil.PirtchStoreRule
import kotlin.time.Duration.Companion.days

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class BackupEstimateInvalidationTest {

  @get:Rule
  val pirtchStore = PirtchStoreRule()

  @Test
  fun `changing the message cutoff clears the remote estimate`() {
    PirtchStore.backup.lastBackupUncompressedSize = 1234L

    PirtchStore.backup.messageCuttoffDuration = 30.days

    assertNull(PirtchStore.backup.lastBackupUncompressedSize)
  }

  @Test
  fun `setting the message cutoff to its current value leaves the estimate alone`() {
    PirtchStore.backup.messageCuttoffDuration = 30.days
    PirtchStore.backup.lastBackupUncompressedSize = 1234L

    PirtchStore.backup.messageCuttoffDuration = 30.days

    assertEquals(1234L, PirtchStore.backup.lastBackupUncompressedSize)
  }

  @Test
  fun `clearing the message cutoff also clears the remote estimate`() {
    PirtchStore.backup.messageCuttoffDuration = 30.days
    PirtchStore.backup.lastBackupUncompressedSize = 1234L

    PirtchStore.backup.messageCuttoffDuration = null

    assertNull(PirtchStore.backup.lastBackupUncompressedSize)
  }

  @Test
  fun `the local estimate survives a cutoff change, since local backups ignore the cutoff`() {
    PirtchStore.backup.lastLocalBackupUncompressedSize = 5678L

    PirtchStore.backup.messageCuttoffDuration = 30.days

    assertEquals(5678L, PirtchStore.backup.lastLocalBackupUncompressedSize)
  }
}
