/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

import androidx.compose.runtime.Composable
import com.android.tools.screenshot.PreviewTest
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.ScreenshotPreviews
import org.pirtch.registration.screens.aepentry.AepInput

class PirtchLoginCredentialEntryScreenScreenshotTests {

  companion object {
    private const val ACCOUNT_ID = "a6b284822e3283d07f2391360a4c2b91"
    private const val RECOVERY_KEY = "uy38jh2778hjjhj8lk19ga61s672jsj089r023s6a57809bap92j2yh5t326vv7t"
  }

  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun PirtchLoginCredentialEntryScreenPreview() {
    Previews.Preview {
      PirtchLoginCredentialEntryScreen(
        state = PirtchLoginCredentialEntryState(
          accountId = ACCOUNT_ID,
          recoveryKey = AepInput.from(RECOVERY_KEY)
        ),
        onEvent = {}
      )
    }
  }

  @PreviewTest
  @ScreenshotPreviews
  @Composable
  fun PirtchLoginCredentialEntryScreenRevealedPreview() {
    Previews.Preview {
      PirtchLoginCredentialEntryScreen(
        state = PirtchLoginCredentialEntryState(
          accountId = ACCOUNT_ID,
          recoveryKey = AepInput.from(RECOVERY_KEY),
          isRecoveryKeyRevealed = true
        ),
        onEvent = {}
      )
    }
  }
}
