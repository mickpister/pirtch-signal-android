/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import org.pirtch.core.util.censor

/**
 * One-shot side effects that need an Activity, and therefore have to be carried out by whatever is hosting the Pirtch
 * Login details screen rather than the screen itself.
 *
 * Actions are logged, so be sure `toString()` contains nothing sensitive.
 */
sealed interface PirtchLoginViewDetailsAction {

  /** Leave the screen. */
  data object NavigateBack : PirtchLoginViewDetailsAction

  /** Launch the system credential manager UI so the user can store the login in their password manager. */
  data object LaunchSaveToPasswordManager : PirtchLoginViewDetailsAction

  /** Tell the user that there is no password manager on the device to save the login into. */
  data object ShowNoPasswordManagerAvailable : PirtchLoginViewDetailsAction

  /** Launch the system document picker so the user can choose where to save the login PDF. */
  data object LaunchSaveAsPdf : PirtchLoginViewDetailsAction

  /** Open the help article on keeping the Pirtch Login safe. */
  data object OpenDoNotShareLearnMoreArticle : PirtchLoginViewDetailsAction

  /** Copy the specified text to the clipboard */
  data class CopyTextToClipboard(val text: String) : PirtchLoginViewDetailsAction {
    override fun toString(): String {
      return "CopyTextToClipboard(text=${text.censor()})"
    }
  }
}
