/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import androidx.annotation.StringRes

/**
 * Whichever snackbar the settings Pirtch Login details screen is showing, if any.
 */
sealed interface SettingsPirtchLoginDetailsSnackbar {
  data object None : SettingsPirtchLoginDetailsSnackbar

  /** There is no password manager on the device to save the login into. */
  data object NoPasswordManagerAvailable : SettingsPirtchLoginDetailsSnackbar

  /** Saving the login as a PDF didn't work, for the reason [messageRes] gives. */
  data class SaveAsPdfFailed(@StringRes val messageRes: Int) : SettingsPirtchLoginDetailsSnackbar
}
