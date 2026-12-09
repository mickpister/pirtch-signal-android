/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediasend.screens.edit

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.models.media.SentMediaQuality
import org.pirtch.core.ui.compose.DayNightPreviews
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.RtlPreview

class QualitySelectorSheetContentScreenshotTests {
  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun QualitySelectorSheetContentStandardPreview() {
    Previews.BottomSheetContentPreview {
      QualitySelectorSheetContent(quality = SentMediaQuality.STANDARD, onQualitySelected = {})
    }
  }

  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun QualitySelectorSheetContentHighPreview() {
    Previews.BottomSheetContentPreview {
      QualitySelectorSheetContent(quality = SentMediaQuality.HIGH, onQualitySelected = {})
    }
  }
}
