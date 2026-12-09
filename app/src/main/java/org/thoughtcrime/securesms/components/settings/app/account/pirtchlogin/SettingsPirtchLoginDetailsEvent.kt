/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import androidx.annotation.StringRes
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreenEvents

/**
 * Everything [SettingsPirtchLoginDetailsViewModel] can be told about. This wraps the events the shared screen emits and
 * adds the ones that only exist in the settings entry point, namely the recovery key reset confirmation flow.
 */
sealed interface SettingsPirtchLoginDetailsEvent {

  /** An event emitted by the shared screen itself. */
  data class Screen(val event: PirtchLoginViewDetailsScreenEvents) : SettingsPirtchLoginDetailsEvent

  /** The user acknowledged what a recovery key reset entails. */
  data object ResetRecoveryKeyConfirmed : SettingsPirtchLoginDetailsEvent

  /** The user backed out of one of the recovery key reset dialogs. */
  data object ResetRecoveryKeyDismissed : SettingsPirtchLoginDetailsEvent

  /** The user agreed to turn off optimized storage so their offloaded media comes back down. */
  data object TurnOffOptimizedStorageClicked : SettingsPirtchLoginDetailsEvent

  /** The reset flow finished and generated a new recovery key. */
  data object RecoveryKeyRotated : SettingsPirtchLoginDetailsEvent

  /** Writing the login PDF to the file the user picked didn't work, for the reason [messageRes] gives. */
  data class SaveAsPdfFailed(@StringRes val messageRes: Int) : SettingsPirtchLoginDetailsEvent

  /** The snackbar finished showing. */
  data object SnackbarDismissed : SettingsPirtchLoginDetailsEvent
}
