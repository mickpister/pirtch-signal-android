/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pinentry

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews

class PinEntryScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun PinEntryScreenPreview() {
    Previews.Preview {
      PinEntryScreen(
        state = PinEntryState(),
        onEvent = {}
      )
    }
  }
}
