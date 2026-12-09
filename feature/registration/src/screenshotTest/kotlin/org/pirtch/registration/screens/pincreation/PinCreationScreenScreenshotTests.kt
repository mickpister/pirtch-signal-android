/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pincreation

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews

class PinCreationScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun PinCreationScreenPreview() {
    Previews.Preview {
      PinCreationScreen(
        state = PinCreationState(isAlphanumericKeyboard = false),
        onEvent = {}
      )
    }
  }
}
