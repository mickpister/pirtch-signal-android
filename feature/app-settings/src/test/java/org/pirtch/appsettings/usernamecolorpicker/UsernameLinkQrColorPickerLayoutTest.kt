/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.usernamecolorpicker

import org.junit.Test
import org.pirtch.appsettings.usernamelinks.QrCodeBadgeTestTags
import org.pirtch.appsettings.usernamelinks.QrCodeState
import org.pirtch.appsettings.usernamelinks.UsernameQrCodeColorScheme
import org.pirtch.core.ui.PirtchLayoutStressTest
import org.pirtch.core.ui.compose.QrCodeData

class UsernameLinkQrColorPickerLayoutTest : PirtchLayoutStressTest() {

  companion object {
    /** The username is user-entered text with no break points, so a long one is allowed to wrap mid-word. */
    private val USER_TEXT = setOf(QrCodeBadgeTestTags.USERNAME)
  }

  @Test
  fun `loading`() = assertPassesLayoutChecks(ignoreTags = USER_TEXT) {
    UsernameLinkQrColorPickerScreen(state = UsernameLinkQrColorPickerState(username = "parker.42"), onEvent = {})
  }

  @Test
  fun `long username`() = assertPassesLayoutChecks(ignoreTags = USER_TEXT) {
    UsernameLinkQrColorPickerScreen(
      state = UsernameLinkQrColorPickerState(
        username = "alexandriamontgomeryfitzge.4567",
        qrCodeData = QrCodeState.Present(QrCodeData.forData("https://signal.me/#eu/asdfasdfasdfasdfasdfasdfasdfasdfasdfasdfasdf")),
        selectedColorScheme = UsernameQrCodeColorScheme.Purple
      ),
      onEvent = {}
    )
  }
}
