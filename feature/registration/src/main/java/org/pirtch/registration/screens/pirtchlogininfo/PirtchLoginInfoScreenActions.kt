/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogininfo

import org.pirtch.core.util.censor

/**
 * Things [PirtchLoginInfoViewModel] needs an activity to do for it, since the credential manager can only be driven
 * from one.
 */
sealed interface PirtchLoginInfoScreenActions {
  /** Hand both halves of the Pirtch Login to the system password manager to store. */
  data class SaveToPasswordManager(val accountId: String, val recoveryKey: String) : PirtchLoginInfoScreenActions {
    override fun toString(): String = "SaveToPasswordManager(accountId=${accountId.censor()}, recoveryKey=${recoveryKey.censor()})"
  }

  /** Read the Pirtch Login back out of the password manager to prove it really landed there. */
  data class ReadBackFromPasswordManager(val accountId: String) : PirtchLoginInfoScreenActions {
    override fun toString(): String = "ReadBackFromPasswordManager(accountId=${accountId.censor()})"
  }

  /** Tell the user that there is no password manager on the device to save the login into. */
  data object ShowNoPasswordManagerAvailable : PirtchLoginInfoScreenActions
}
