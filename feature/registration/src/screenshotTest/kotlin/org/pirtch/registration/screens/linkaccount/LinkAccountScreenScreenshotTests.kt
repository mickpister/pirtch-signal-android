/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.linkaccount

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.QrCodeData
import org.pirtch.core.ui.compose.ScreenshotPreviews
import org.pirtch.registration.screens.quickrestore.QrState

class LinkAccountScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun LinkAccountScreenPreview() {
    Previews.Preview {
      LinkAccountScreen(
        state = LinkAccountScreenState(
          qrCodeState = QrState.Loaded(qrCodeData = QrCodeData.forData("sgnl://rereg?uuid=test&pub_key=test", true)),
          displayQrOverlay = false
        ),
        onEvent = {}
      )
    }
  }
}
