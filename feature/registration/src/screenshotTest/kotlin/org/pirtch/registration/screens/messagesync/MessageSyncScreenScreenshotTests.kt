/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.messagesync

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews
import org.pirtch.core.util.kibiBytes
import org.pirtch.core.util.mebiBytes
import org.pirtch.registration.screens.messagesync.MessageSyncScreenState.Stage

class MessageSyncScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun MessageSyncScreenPreview() {
    Previews.Preview {
      MessageSyncScreen(
        state = MessageSyncScreenState(
          stage = Stage.Downloading(downloaded = 1.mebiBytes, total = 3300.kibiBytes)
        ),
        onEvent = {}
      )
    }
  }

  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun MessageSyncScreenPreparingPreview() {
    Previews.Preview {
      MessageSyncScreen(
        state = MessageSyncScreenState(stage = Stage.Preparing),
        onEvent = {}
      )
    }
  }

  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun MessageSyncScreenRestoringPreview() {
    Previews.Preview {
      MessageSyncScreen(
        state = MessageSyncScreenState(
          stage = Stage.Restoring(restored = 2.mebiBytes, total = 3300.kibiBytes)
        ),
        onEvent = {}
      )
    }
  }

  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun MessageSyncScreenFinishingPreview() {
    Previews.Preview {
      MessageSyncScreen(
        state = MessageSyncScreenState(stage = Stage.Finishing),
        onEvent = {}
      )
    }
  }
}
