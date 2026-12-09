/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.pirtchlogin.viewdetails

sealed class PirtchLoginViewDetailsScreenEvents {
  /** The user tapped the back arrow. */
  data object BackClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user chose to store the credentials with the system password manager. */
  data object SaveToPasswordManagerClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user confirmed they want to save to their password manager. */
  data object SaveToPasswordManagerConfirmed : PirtchLoginViewDetailsScreenEvents()

  /** The user backed out of the save to password manager confirmation. */
  data object SaveToPasswordManagerConfirmationDismissed : PirtchLoginViewDetailsScreenEvents()

  /** The user chose to save the credentials as a PDF. */
  data object SaveAsPdfClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user chose to start the flow that replaces their recovery key with a new one. */
  data object ResetRecoveryKeyClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user tapped the copy button on the account ID field. */
  data object CopyAccountIdClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user tapped the copy button on the recovery key field. */
  data object CopyRecoveryKeyClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user acknowledged the do-not-share warning, so the copy or save they started should go ahead. */
  data object DoNotShareWarningGotItClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user tapped "learn more" on the do-not-share warning. */
  data object DoNotShareWarningLearnMoreClicked : PirtchLoginViewDetailsScreenEvents()

  /** The user dismissed the do-not-share warning without acknowledging it. */
  data object DoNotShareWarningDismissed : PirtchLoginViewDetailsScreenEvents()
}
