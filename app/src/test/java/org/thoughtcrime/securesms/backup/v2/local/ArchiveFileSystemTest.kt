/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.local

import android.app.Application
import android.content.Context
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import assertk.assertThat
import assertk.assertions.isFalse
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class ArchiveFileSystemTest {

  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun `openForRestore succeeds when given the parent directory`() {
    val parent = temporaryFolder.newFolder()
    buildPirtchBackupsStructure(parent)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(parent))

    assertThat(result).isNotNull()
  }

  @Test
  fun `openForRestore isRootedAtPirtchBackups is false when given the parent directory`() {
    val parent = temporaryFolder.newFolder()
    buildPirtchBackupsStructure(parent)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(parent))!!

    assertThat(result.isRootedAtPirtchBackups).isFalse()
  }

  @Test
  fun `openForRestore succeeds when given the PirtchBackups directory directly`() {
    val parent = temporaryFolder.newFolder()
    val pirtchBackups = buildPirtchBackupsStructure(parent)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(pirtchBackups))

    assertThat(result).isNotNull()
  }

  @Test
  fun `openForRestore isRootedAtPirtchBackups is true when given the PirtchBackups directory directly`() {
    val parent = temporaryFolder.newFolder()
    val pirtchBackups = buildPirtchBackupsStructure(parent)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(pirtchBackups))!!

    assertThat(result.isRootedAtPirtchBackups).isTrue()
  }

  @Test
  fun `openForRestore isRootedAtPirtchBackups is false when parent is named PirtchBackups but contains a real PirtchBackups subfolder`() {
    val outerPirtchBackups = temporaryFolder.newFolder(ArchiveFileSystem.MAIN_DIRECTORY_NAME)
    buildPirtchBackupsStructure(outerPirtchBackups)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(outerPirtchBackups))!!

    assertThat(result.isRootedAtPirtchBackups).isFalse()
  }

  @Test
  fun `openForRestore returns null for a directory named PirtchBackups without expected structure`() {
    val fakePirtchBackups = temporaryFolder.newFolder(ArchiveFileSystem.MAIN_DIRECTORY_NAME)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(fakePirtchBackups))

    assertThat(result).isNull()
  }

  @Test
  fun `openForRestore returns null for an unrelated directory`() {
    val unrelated = temporaryFolder.newFolder("SomeOtherFolder")

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(unrelated))

    assertThat(result).isNull()
  }

  @Test
  fun `openForRestore succeeds when the archive lives in a differently-named directory`() {
    val renamed = temporaryFolder.newFolder("Pirtch")
    buildArchiveContents(renamed)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(renamed))

    assertThat(result).isNotNull()
  }

  @Test
  fun `openForRestore isRootedAtPirtchBackups is true for a differently-named archive directory`() {
    val renamed = temporaryFolder.newFolder("Pirtch")
    buildArchiveContents(renamed)

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(renamed))!!

    assertThat(result.isRootedAtPirtchBackups).isTrue()
  }

  @Test
  fun `openForRestore returns null for a differently-named directory that only contains a files folder`() {
    val renamed = temporaryFolder.newFolder("Pirtch")
    renamed.resolve("files").mkdir()

    val result = ArchiveFileSystem.openForRestore(context, DocumentFile.fromFile(renamed))

    assertThat(result).isNull()
  }

  /**
   * Creates the PirtchBackups directory structure inside [parent] and returns the PirtchBackups directory.
   */
  private fun buildPirtchBackupsStructure(parent: java.io.File): java.io.File {
    val pirtchBackups = parent.resolve(ArchiveFileSystem.MAIN_DIRECTORY_NAME).also { it.mkdir() }
    pirtchBackups.resolve("files").mkdir()
    return pirtchBackups
  }

  /**
   * Creates the raw archive contents (a "files" directory and a snapshot directory) directly inside [dir].
   */
  private fun buildArchiveContents(dir: java.io.File) {
    dir.resolve("files").mkdir()
    dir.resolve("${ArchiveFileSystem.BACKUP_DIRECTORY_PREFIX}-2026-01-01-00-00-00").mkdir()
  }
}
