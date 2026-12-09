/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.registration.screens.aepentry.AepInput
import org.pirtch.registration.screens.shared.AccountIdFormat

/**
 * The events that mean the same thing no matter which job [PirtchLoginCredentialEntryScreen] is doing, so that the view
 * model behind each [PirtchLoginCredentialEntryState.Mode] only has to handle the ones that differ.
 */
object PirtchLoginCredentialEntryScreenEventHandler {

  fun applyEvent(state: PirtchLoginCredentialEntryState, event: PirtchLoginCredentialEntryScreenEvents): PirtchLoginCredentialEntryState {
    return when (event) {
      is PirtchLoginCredentialEntryScreenEvents.AccountIdChanged -> {
        val accountId = AccountIdFormat.normalizeAndTruncate(event.value)
        state.copy(accountId = accountId, accountIdError = AccountIdFormat.validate(accountId), isAccountIdPrefilled = false, areCredentialsIncorrect = false)
      }

      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyChanged -> {
        state.copy(recoveryKey = AepInput.from(event.value, state.recoveryKey.error), areCredentialsIncorrect = false)
      }

      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyVisibilityToggled -> {
        state.copy(isRecoveryKeyRevealed = !state.isRecoveryKeyRevealed)
      }

      is PirtchLoginCredentialEntryScreenEvents.DismissError -> {
        state.copy(loginError = null)
      }

      else -> throw UnsupportedOperationException("This event is not handled generically!")
    }
  }

  /**
   * Fills both fields from the password manager, keeping the current account ID if none came back. Callers check the
   * result straight away if it [PirtchLoginCredentialEntryState.isNextEnabled].
   */
  fun applyPasswordManagerCredential(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected
  ): PirtchLoginCredentialEntryState {
    val accountId = AccountIdFormat.normalizeAndTruncate(event.accountId).ifEmpty { state.accountId }
    return state.copy(
      accountId = accountId,
      accountIdError = AccountIdFormat.validate(accountId),
      isAccountIdPrefilled = false,
      recoveryKey = AepInput.from(event.recoveryKey),
      areCredentialsIncorrect = false
    )
  }

  /** Whether the account ID and recovery key in [state] are the given login. */
  fun matchesLogin(state: PirtchLoginCredentialEntryState, aci: ACI, aep: AccountEntropyPool): Boolean {
    return AccountIdFormat.toAciOrNull(state.accountId) == aci && state.recoveryKey.normalized == aep.value
  }
}
