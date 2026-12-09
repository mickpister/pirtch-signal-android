/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.migrations

import android.app.Application
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import io.mockk.verify
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.util.logging.Log
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.database.AttachmentTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.JobManager
import org.thoughtcrime.securesms.jobs.BackupMessagesJob
import org.thoughtcrime.securesms.testutil.MockAppDependenciesRule
import org.thoughtcrime.securesms.testutil.MockPirtchStoreRule
import org.thoughtcrime.securesms.testutil.SystemOutLogger
import kotlin.time.Duration.Companion.days

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class LocalArchiveReconciliationMigrationJobTest {

  @get:Rule
  val mockPirtchStore = MockPirtchStoreRule()

  @get:Rule
  val appDependencies = MockAppDependenciesRule()

  private lateinit var jobManager: JobManager
  private lateinit var attachments: AttachmentTable

  @Before
  fun setUp() {
    Log.initialize(SystemOutLogger())
    jobManager = AppDependencies.jobManager

    attachments = mockk(relaxed = true)
    mockkObject(PirtchDatabase.Companion)
    every { PirtchDatabase.attachments } returns attachments
  }

  @After
  fun tearDown() {
    unmockkObject(PirtchDatabase.Companion)
  }

  @Test
  fun givenUserDoesNotBackUpMedia_whenIRunMigration_thenIResetLocalBackupMediaAndDoNotEnqueueReconciliation() {
    every { mockPirtchStore.backup.backsUpMedia } returns false

    LocalArchiveReconciliationMigrationJob().run()

    verify(exactly = 1) { attachments.resetArchiveTransferStateForLocalBackupMedia() }
    verify(exactly = 0) { jobManager.startChain(any<BackupMessagesJob>()) }
  }

  @Test
  fun givenMediaBackupUserNotInBadState_whenIRunMigration_thenIDoNotEnqueueReconciliation() {
    every { mockPirtchStore.backup.backsUpMedia } returns true
    every { attachments.hasArchiveFinishedLocalBackupMedia() } returns false

    LocalArchiveReconciliationMigrationJob().run()

    verify(exactly = 0) { jobManager.startChain(any<BackupMessagesJob>()) }
  }

  @Test
  fun givenMediaBackupUserInBadState_whenIRunMigration_thenIEnqueueReconciliation() {
    every { mockPirtchStore.backup.backsUpMedia } returns true
    every { attachments.hasArchiveFinishedLocalBackupMedia() } returns true

    LocalArchiveReconciliationMigrationJob().run()

    verify(exactly = 1) { mockPirtchStore.backup.localRestoreReconcilePending = true }
    verify(exactly = 1) { jobManager.startChain(any<BackupMessagesJob>()) }
  }

  /**
   * Guards against reintroducing a registration-age skip. A user who restored from a local backup and only later enabled remote backups may have registered
   * long ago yet never had a reconciliation heal them, so being in the bad state must expedite reconciliation regardless of how long ago they registered.
   */
  @Test
  fun givenMediaBackupUserInBadStateWhoRegisteredLongAgo_whenIRunMigration_thenIStillEnqueueReconciliation() {
    every { mockPirtchStore.backup.backsUpMedia } returns true
    every { mockPirtchStore.account.registeredAtTimestamp } returns System.currentTimeMillis() - 365.days.inWholeMilliseconds
    every { attachments.hasArchiveFinishedLocalBackupMedia() } returns true

    LocalArchiveReconciliationMigrationJob().run()

    verify(exactly = 1) { jobManager.startChain(any<BackupMessagesJob>()) }
  }
}
