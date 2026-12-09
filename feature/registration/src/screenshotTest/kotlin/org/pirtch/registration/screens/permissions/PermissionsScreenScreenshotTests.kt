/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

@file:OptIn(ExperimentalPermissionsApi::class)

package org.pirtch.registration.screens.permissions

import android.Manifest
import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews
import org.pirtch.registration.screens.util.MockMultiplePermissionsState
import org.pirtch.registration.screens.util.MockPermissionsState

class PermissionsScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun PermissionsScreenPreview() {
    Previews.Preview {
      PermissionsScreen(
        permissionsState = MockMultiplePermissionsState(
          permissions = listOf(
            Manifest.permission.POST_NOTIFICATIONS,
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS,
            Manifest.permission.READ_PHONE_STATE,
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
          ).map { MockPermissionsState(it) }
        ),
        onProceed = {}
      )
    }
  }
}
