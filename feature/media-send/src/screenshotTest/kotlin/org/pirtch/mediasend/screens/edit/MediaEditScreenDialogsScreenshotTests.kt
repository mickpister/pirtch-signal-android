/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediasend.screens.edit

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.DayNightPreviews
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.RtlPreview

class MediaEditScreenDialogsScreenshotTests {
  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun DiscardEditsConfirmationDialogPreview() {
    Previews.Preview {
      MediaEditScreenDialogs.DiscardEditsConfirmationDialog(
        onDiscard = {},
        onDismiss = {}
      )
    }
  }

  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun AddToGroupStoryConfirmationDialogPreview() {
    Previews.Preview {
      MediaEditScreenDialogs.AddToGroupStoryConfirmationDialog(
        groupName = "Pirtch Android",
        onAddToStory = {},
        onDeny = {},
        onDismissRequest = {}
      )
    }
  }

  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun SaveToStorageConfirmationDialogPreview() {
    Previews.Preview {
      MediaEditScreenDialogs.SaveToStorageConfirmationDialog(
        onSave = {},
        onDismissRequest = {}
      )
    }
  }

  @PreviewTest
  @DayNightPreviews
  @RtlPreview
  @Composable
  fun SavingToStorageProgressDialogPreview() {
    Previews.Preview {
      MediaEditScreenDialogs.SavingToStorageProgressDialog()
    }
  }
}
