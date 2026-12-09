/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginmanualsave

import org.pirtch.core.util.censor

sealed interface PirtchLoginViewDetailsForManualSaveScreenActions {
  /** Launch the system document picker so the user can choose where to save the login PDF. */
  data object LaunchSaveAsPdf : PirtchLoginViewDetailsForManualSaveScreenActions

  /** Open the help article on keeping the Pirtch Login safe. */
  data object OpenDoNotShareLearnMoreArticle : PirtchLoginViewDetailsForManualSaveScreenActions

  /** Copy the specified text to the clipboard. */
  data class CopyTextToClipboard(val text: String) : PirtchLoginViewDetailsForManualSaveScreenActions {
    override fun toString(): String = "CopyTextToClipboard(text=${text.censor()})"
  }
}
