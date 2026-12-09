/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginmanualsave

import org.pirtch.registration.RegistrationFlowState

sealed class PirtchLoginViewDetailsForManualSaveScreenEvents {
  /** The parent registration flow state changed. */
  data class ParentStateChanged(val parentState: RegistrationFlowState) : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user tapped the back arrow. */
  data object BackClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user tapped the copy button on the account ID field. */
  data object CopyAccountIdClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user tapped the copy button on the recovery key field. */
  data object CopyRecoveryKeyClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user chose to save the credentials as a PDF. */
  data object SaveAsPdfClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user says they're done recording their login. */
  data object ContinueClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user confirmed on the sheet that their login really is saved. */
  data object ConfirmSavedContinueClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user tapped "show login info again" on the sheet, sending them back to the keys. */
  data object ShowLoginInfoAgainClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user dismissed the confirm-you-saved-it sheet without answering it. */
  data object ConfirmSavedSheetDismissed : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user acknowledged the do-not-share warning, so the copy or save they started should go ahead. */
  data object DoNotShareWarningGotItClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user tapped "learn more" on the do-not-share warning. */
  data object DoNotShareWarningLearnMoreClicked : PirtchLoginViewDetailsForManualSaveScreenEvents()

  /** The user dismissed the do-not-share warning without acknowledging it. */
  data object DoNotShareWarningDismissed : PirtchLoginViewDetailsForManualSaveScreenEvents()
}
