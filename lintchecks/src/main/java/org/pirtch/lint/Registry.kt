package org.pirtch.lint

import com.android.tools.lint.client.api.IssueRegistry
import com.android.tools.lint.client.api.Vendor
import com.android.tools.lint.detector.api.CURRENT_API

class Registry : IssueRegistry() {
  override val vendor = Vendor(
    vendorName = "Pirtch",
    identifier = "Pirtch",
    feedbackUrl = "Pirtch",
    contact = "Pirtch"
  )

  override val issues = listOf(
    PirtchLogDetector.LOG_NOT_PIRTCH,
    PirtchLogDetector.LOG_NOT_APP,
    PirtchLogDetector.INLINE_TAG,
    VersionCodeDetector.VERSION_CODE_USAGE,
    AlertDialogBuilderDetector.ALERT_DIALOG_BUILDER_USAGE,
    BlockingGetDetector.UNSAFE_BLOCKING_GET,
    RecipientIdDatabaseDetector.RECIPIENT_ID_DATABASE_REFERENCE_ISSUE,
    ThreadIdDatabaseDetector.THREAD_ID_DATABASE_REFERENCE_ISSUE,
    StartForegroundServiceDetector.START_FOREGROUND_SERVICE_ISSUE,
    CardViewDetector.CARD_VIEW_USAGE,
    SystemOutPrintLnDetector.SYSTEM_OUT_PRINTLN_USAGE,
    SystemOutPrintLnDetector.KOTLIN_IO_PRINTLN_USAGE
  )

  override val api = CURRENT_API
}
