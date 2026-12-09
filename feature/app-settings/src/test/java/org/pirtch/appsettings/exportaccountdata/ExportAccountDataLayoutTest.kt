/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.exportaccountdata

import org.junit.Test
import org.pirtch.appsettings.exportaccountdata.ExportAccountDataState.Dialog
import org.pirtch.core.ui.PirtchLayoutStressTest

class ExportAccountDataLayoutTest : PirtchLayoutStressTest() {

  @Test
  fun `txt selected`() = assertPassesLayoutChecks {
    ExportAccountDataScreen(state = ExportAccountDataState(format = ExportAccountDataFormat.TXT), onEvent = {})
  }

  @Test
  fun `json selected`() = assertPassesLayoutChecks {
    ExportAccountDataScreen(state = ExportAccountDataState(format = ExportAccountDataFormat.JSON), onEvent = {})
  }

  @Test
  fun `confirming the export`() = assertPassesLayoutChecks {
    ExportAccountDataScreen(state = ExportAccountDataState(dialog = Dialog.ConfirmExport), onEvent = {})
  }

  @Test
  fun `generating the report`() = assertPassesLayoutChecks {
    ExportAccountDataScreen(state = ExportAccountDataState(dialog = Dialog.GeneratingReport), onEvent = {})
  }

  @Test
  fun `report generation failed`() = assertPassesLayoutChecks {
    ExportAccountDataScreen(state = ExportAccountDataState(dialog = Dialog.ReportGenerationFailed), onEvent = {})
  }
}
