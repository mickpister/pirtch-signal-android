/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.localbackuprestore

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews

class LocalBackupRestoreScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun LocalBackupRestoreScreenPreview() {
    Previews.Preview {
      LocalBackupRestoreScreen(
        state = LocalBackupRestoreState(restorePhase = LocalBackupRestoreState.RestorePhase.SelectFolder),
        onEvent = {}
      )
    }
  }
}
