/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.aepentry

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews

class EnterAepScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun EnterAepScreenPreview() {
    Previews.Preview {
      EnterAepScreen(
        state = EnterAepState(isPasswordManagerAvailable = true),
        onEvent = {}
      )
    }
  }
}
