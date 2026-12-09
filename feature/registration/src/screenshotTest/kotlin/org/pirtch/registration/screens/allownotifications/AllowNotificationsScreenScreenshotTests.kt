/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

@file:OptIn(ExperimentalPermissionsApi::class)

package org.pirtch.registration.screens.allownotifications

import android.Manifest
import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews
import org.pirtch.registration.screens.util.MockPermissionsState

class AllowNotificationsScreenScreenshotTests {
  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun AllowNotificationsScreenPreview() {
    Previews.Preview {
      AllowNotificationsScreen(
        permissionState = MockPermissionsState(permission = Manifest.permission.POST_NOTIFICATIONS),
        onProceed = {}
      )
    }
  }
}
