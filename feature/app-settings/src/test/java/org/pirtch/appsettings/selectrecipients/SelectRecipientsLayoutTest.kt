/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.selectrecipients

import org.junit.Test
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.ui.PirtchLayoutStressTest

class SelectRecipientsLayoutTest : PirtchLayoutStressTest() {

  @Test
  fun `nobody picked`() = assertPassesLayoutChecks {
    SelectRecipientsScreen(state = SelectRecipientsState(), onEvent = {})
  }

  @Test
  fun `saving`() = assertPassesLayoutChecks {
    SelectRecipientsScreen(state = SelectRecipientsState(selection = setOf(RecipientId.from(1L)), isSaving = true), onEvent = {})
  }
}
