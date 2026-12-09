/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.restoreselection

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews

class ArchiveRestoreSelectionScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun ArchiveRestoreSelectionScreenPreview() {
    Previews.Preview {
      ArchiveRestoreSelectionScreen(
        state = ArchiveRestoreSelectionState(
          restoreOptions = listOf(
            ArchiveRestoreOption.PirtchSecureBackup,
            ArchiveRestoreOption.LocalBackup,
            ArchiveRestoreOption.DeviceTransfer,
            ArchiveRestoreOption.None
          )
        ),
        onEvent = {}
      )
    }
  }
}
