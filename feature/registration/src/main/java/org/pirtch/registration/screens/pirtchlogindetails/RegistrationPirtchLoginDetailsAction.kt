/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogindetails

import org.pirtch.core.util.censor

sealed interface RegistrationPirtchLoginDetailsAction {
  /** Launch the system document picker so the user can choose where to save the login PDF. */
  data object LaunchSaveAsPdf : RegistrationPirtchLoginDetailsAction

  /** Open the help article on keeping the Pirtch Login safe. */
  data object OpenDoNotShareLearnMoreArticle : RegistrationPirtchLoginDetailsAction

  /** Copy the specified text to the clipboard. */
  data class CopyTextToClipboard(val text: String) : RegistrationPirtchLoginDetailsAction {
    override fun toString(): String {
      return "CopyTextToClipboard(text=${text.censor()})"
    }
  }
}
