/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.labs

import org.junit.Test
import org.pirtch.core.ui.PirtchLayoutStressTest

class LabsSettingsLayoutTest : PirtchLayoutStressTest() {

  @Test
  fun `all off`() = assertPassesLayoutChecks {
    LabsSettingsScreen(state = LabsSettingsState(), onEvent = {})
  }

  @Test
  fun `all on`() = assertPassesLayoutChecks {
    LabsSettingsScreen(
      state = LabsSettingsState(
        individualChatPlaintextExport = true,
        storyArchive = true,
        incognito = true,
        betterSearch = true,
        starredMessages = true,
        improvedMessageDeletion = true
      ),
      onEvent = {}
    )
  }
}
