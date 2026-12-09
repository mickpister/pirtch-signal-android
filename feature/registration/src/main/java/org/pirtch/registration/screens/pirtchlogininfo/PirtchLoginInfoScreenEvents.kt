/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogininfo

import org.pirtch.passwordmanager.CredentialManagerResult
import org.pirtch.passwordmanager.UsernamePasswordCredential
import org.pirtch.registration.RegistrationFlowState

sealed class PirtchLoginInfoScreenEvents {
  /** The parent registration flow state changed. */
  data class ParentStateChanged(val parentState: RegistrationFlowState) : PirtchLoginInfoScreenEvents()

  /** The user tapped "view details" on the credential card to reveal the full values. */
  data object ViewDetailsClicked : PirtchLoginInfoScreenEvents()

  /** The user chose to store the credentials with the system password manager. */
  data object SaveToPasswordManagerClicked : PirtchLoginInfoScreenEvents()

  /** The user confirmed they want to save to their password manager. */
  data object SaveToPasswordManagerConfirmed : PirtchLoginInfoScreenEvents()

  /** The user backed out of the save to password manager confirmation. */
  data object SaveToPasswordManagerConfirmationDismissed : PirtchLoginInfoScreenEvents()

  /** The password manager finished with the save, one way or another. */
  data class SaveToPasswordManagerCompleted(val result: CredentialManagerResult) : PirtchLoginInfoScreenEvents()

  /** The user is ready to have the login they just saved checked. */
  data object ConfirmSavedContinueClicked : PirtchLoginInfoScreenEvents()

  /** The user wants to look at their login again rather than confirm it right now. */
  data object SeeLoginInfoAgainClicked : PirtchLoginInfoScreenEvents()

  /** The user dismissed the confirm-you-saved-it sheet without answering it. */
  data object ConfirmSavedSheetDismissed : PirtchLoginInfoScreenEvents()

  /** The password manager handed back what it had stored, or null if nothing came back. */
  data class SavedCredentialRetrieved(val credential: UsernamePasswordCredential?) : PirtchLoginInfoScreenEvents()

  /** The user chose to record the credentials themselves rather than using a password manager. */
  data object SaveManuallyClicked : PirtchLoginInfoScreenEvents()

  /** The user dismissed the failed-save dialog. */
  data object SaveFailedDialogDismissed : PirtchLoginInfoScreenEvents()

  /** The user dismissed the dialog saying the saved login couldn't be confirmed. */
  data object SaveNotConfirmedDialogDismissed : PirtchLoginInfoScreenEvents()

  /** The user dismissed the unknown error dialog. */
  data object UnknownErrorDialogDismissed : PirtchLoginInfoScreenEvents()
}
