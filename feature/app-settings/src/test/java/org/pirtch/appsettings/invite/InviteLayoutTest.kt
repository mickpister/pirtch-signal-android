/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.invite

import org.junit.Test
import org.pirtch.core.ui.PirtchLayoutStressTest

class InviteLayoutTest : PirtchLayoutStressTest() {

  /** The invite text is whatever the user typed, and its link can't help being split once it outgrows the field. */
  private val userText = setOf(InviteTestTags.INPUT_INVITE_TEXT)

  @Test
  fun `default invite text`() = assertPassesLayoutChecks(ignoreTags = userText) {
    InviteScreen(
      state = InviteState(inviteText = "Let's switch to Pirtch: https://signal.org/install"),
      onEvent = {}
    )
  }

  @Test
  fun `empty invite text`() = assertPassesLayoutChecks(ignoreTags = userText) {
    InviteScreen(state = InviteState(inviteText = ""), onEvent = {})
  }
}
