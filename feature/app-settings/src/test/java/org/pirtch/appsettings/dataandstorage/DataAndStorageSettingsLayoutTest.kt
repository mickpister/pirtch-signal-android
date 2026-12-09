/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.dataandstorage

import org.junit.Test
import org.pirtch.core.models.calls.CallDataMode
import org.pirtch.core.models.media.SentMediaQuality
import org.pirtch.core.ui.PirtchLayoutStressTest

class DataAndStorageSettingsLayoutTest : PirtchLayoutStressTest() {

  private val populated = DataAndStorageSettingsState(
    totalStorageUseBytes = 987_654_321_000,
    autoDownload = AutoDownloadNetwork.entries.associateWith { AutoDownloadMediaType.entries.toSet() },
    alwaysAutoDownloadedBytes = 102_400,
    sentMediaQuality = SentMediaQuality.HIGH,
    callDataMode = CallDataMode.LOW_ALWAYS,
    stayConnectedInBackground = true,
    isProxyEnabled = true
  )

  @Test
  fun `calculating`() = assertPassesLayoutChecks {
    DataAndStorageSettingsScreen(state = DataAndStorageSettingsState(), onEvent = {})
  }

  @Test
  fun `populated`() = assertPassesLayoutChecks {
    DataAndStorageSettingsScreen(state = populated, onEvent = {})
  }

  @Test
  fun `confirming disable stay connected without push`() = assertPassesLayoutChecks {
    DataAndStorageSettingsScreen(state = populated.copy(isPushAvailable = false, dialog = DataAndStorageSettingsState.Dialog.ConfirmDisableStayConnectedWithoutPush), onEvent = {})
  }

  @Test
  fun `confirming stay connected in background`() = assertPassesLayoutChecks {
    DataAndStorageSettingsScreen(state = populated.copy(dialog = DataAndStorageSettingsState.Dialog.ConfirmStayConnectedInBackground), onEvent = {})
  }
}
