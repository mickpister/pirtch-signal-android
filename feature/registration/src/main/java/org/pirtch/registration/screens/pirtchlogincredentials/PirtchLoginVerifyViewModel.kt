/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log

/**
 * Drives [PirtchLoginCredentialEntryScreen] in [PirtchLoginCredentialEntryState.Mode.Verify], where a user who is
 * already logged in types their Pirtch Login in to prove they still know it.
 *
 * Like confirming a freshly-saved login, nothing here talks to the service: the account's ID and recovery key are
 * already on the device, so verifying is a local comparison. That keeps it quick enough to finish with a single tap
 * through the password manager.
 */
class PirtchLoginVerifyViewModel(
  private val expectedAci: ACI,
  private val expectedAep: AccountEntropyPool
) : EventDrivenViewModel<PirtchLoginCredentialEntryScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(PirtchLoginVerifyViewModel::class)
  }

  private val _state = MutableStateFlow(PirtchLoginCredentialEntryState(mode = PirtchLoginCredentialEntryState.Mode.Verify))
  val state: StateFlow<PirtchLoginCredentialEntryState> = _state.asStateFlow()

  private val _actions = Channel<PirtchLoginVerifyActions>(Channel.BUFFERED)
  val actions: Flow<PirtchLoginVerifyActions> = _actions.receiveAsFlow()

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: PirtchLoginCredentialEntryScreenEvents) {
    applyEvent(_state.value, event, { _actions.send(it) }) { _state.value = it }
  }

  @VisibleForTesting
  suspend fun applyEvent(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents,
    actionEmitter: suspend (PirtchLoginVerifyActions) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    when (event) {
      is PirtchLoginCredentialEntryScreenEvents.AccountIdChanged,
      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyChanged,
      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyVisibilityToggled,
      is PirtchLoginCredentialEntryScreenEvents.DismissError -> {
        stateEmitter(PirtchLoginCredentialEntryScreenEventHandler.applyEvent(state, event))
      }

      is PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected -> {
        applyPasswordManagerCredentialSelected(state, event, actionEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.BackClicked -> {
        actionEmitter(PirtchLoginVerifyActions.Close)
      }

      is PirtchLoginCredentialEntryScreenEvents.NeedHelpClicked -> {
        actionEmitter(PirtchLoginVerifyActions.OpenNeedHelpArticle)
      }

      is PirtchLoginCredentialEntryScreenEvents.NextClicked -> {
        applyNextClicked(state, actionEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.ShowLoginInfoAgainClicked -> {
        error("There is no 'show login info again' button in ${PirtchLoginCredentialEntryState.Mode.Verify} mode, so this event can't happen.")
      }

      is PirtchLoginCredentialEntryScreenEvents.TwoFactorCodeEntered,
      is PirtchLoginCredentialEntryScreenEvents.PasskeyAssertionReceived -> {
        error("Verifying a login never talks to the service, so it can never ask for a second factor.")
      }
    }
  }

  /**
   * Fills both fields from the password manager, then checks the pair straight away if what came back is complete.
   */
  private suspend fun applyPasswordManagerCredentialSelected(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected,
    actionEmitter: suspend (PirtchLoginVerifyActions) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val filledState = PirtchLoginCredentialEntryScreenEventHandler.applyPasswordManagerCredential(state, event)

    stateEmitter(filledState)

    if (filledState.isNextEnabled) {
      Log.i(TAG, "[CredentialSelected] The password manager supplied a complete login. Checking it.")
      applyNextClicked(filledState, actionEmitter, stateEmitter)
    } else {
      Log.w(TAG, "[CredentialSelected] The password manager supplied a login we can't check as-is. Leaving it in the fields for the user to fix.")
    }
  }

  /**
   * Compares what the user typed against the account's login. A mismatch is flagged on both fields rather than one,
   * since either half could be the one they got wrong.
   */
  private suspend fun applyNextClicked(
    state: PirtchLoginCredentialEntryState,
    actionEmitter: suspend (PirtchLoginVerifyActions) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val matches = PirtchLoginCredentialEntryScreenEventHandler.matchesLogin(state, expectedAci, expectedAep)

    if (matches) {
      Log.i(TAG, "[Next] The user typed in the login that matches their account.")
      actionEmitter(PirtchLoginVerifyActions.Verified)
    } else {
      Log.w(TAG, "[Next] What the user typed doesn't match their account's login.")
      stateEmitter(state.copy(areCredentialsIncorrect = true))
    }
  }
}
