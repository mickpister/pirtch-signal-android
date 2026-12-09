/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.passkeysetup

import org.junit.Test
import org.pirtch.core.ui.PirtchLayoutStressTest

class PasskeySetupLayoutTest : PirtchLayoutStressTest() {

  @Test
  fun `default`() = assertPassesLayoutChecks {
    PasskeySetupScreen(state = PasskeySetupState(), onEvent = {})
  }
}
