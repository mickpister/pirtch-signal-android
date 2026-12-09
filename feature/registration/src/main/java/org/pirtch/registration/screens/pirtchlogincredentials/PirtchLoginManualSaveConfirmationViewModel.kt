/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import org.pirtch.registration.RegistrationRoute
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.registration.screens.util.navigateTo

/**
 * Drives [PirtchLoginCredentialEntryScreen] in [PirtchLoginCredentialEntryState.Mode.ConfirmSaved], where the user
 * types back the Pirtch Login they were just shown to prove they recorded it.
 *
 * Nothing here talks to the service: the account already exists and the credentials are sitting in the parent flow
 * state, so confirming is a local comparison against what the user was handed.
 */
class PirtchLoginManualSaveConfirmationViewModel(
  private val parentState: StateFlow<RegistrationFlowState>,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit
) : EventDrivenViewModel<PirtchLoginCredentialEntryScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(PirtchLoginManualSaveConfirmationViewModel::class)
  }

  private val _state = MutableStateFlow(PirtchLoginCredentialEntryState(mode = PirtchLoginCredentialEntryState.Mode.ConfirmSaved))
  val state: StateFlow<PirtchLoginCredentialEntryState> = _state.asStateFlow()

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: PirtchLoginCredentialEntryScreenEvents) {
    applyEvent(_state.value, event, parentState.value, parentEventEmitter) { _state.value = it }
  }

  @VisibleForTesting
  fun applyEvent(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents,
    parentState: RegistrationFlowState,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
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
        applyPasswordManagerCredentialSelected(state, event, parentState, parentEventEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.BackClicked,
      is PirtchLoginCredentialEntryScreenEvents.ShowLoginInfoAgainClicked -> {
        parentEventEmitter.navigateBack()
      }

      is PirtchLoginCredentialEntryScreenEvents.NextClicked -> {
        applyNextClicked(state, parentState, parentEventEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.NeedHelpClicked -> {
        error("There is no 'need help' button in ${PirtchLoginCredentialEntryState.Mode.ConfirmSaved} mode, so this event can't happen.")
      }

      is PirtchLoginCredentialEntryScreenEvents.TwoFactorCodeEntered,
      is PirtchLoginCredentialEntryScreenEvents.PasskeyAssertionReceived -> {
        error("Confirming a saved login never talks to the service, so it can never ask for a second factor.")
      }
    }
  }

  /**
   * Fills both fields from the password manager, then checks the pair straight away if what came back is complete.
   */
  private fun applyPasswordManagerCredentialSelected(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected,
    parentState: RegistrationFlowState,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val filledState = PirtchLoginCredentialEntryScreenEventHandler.applyPasswordManagerCredential(state, event)

    stateEmitter(filledState)

    if (filledState.isNextEnabled) {
      Log.i(TAG, "[CredentialSelected] The password manager supplied a complete login. Checking it.")
      applyNextClicked(filledState, parentState, parentEventEmitter, stateEmitter)
    } else {
      Log.w(TAG, "[CredentialSelected] The password manager supplied a login we can't check as-is. Leaving it in the fields for the user to fix.")
    }
  }

  /**
   * Compares what the user typed against the login they were shown. A mismatch is flagged on both fields rather than
   * one, since either half could be the one they mis-copied.
   */
  private fun applyNextClicked(
    state: PirtchLoginCredentialEntryState,
    parentState: RegistrationFlowState,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val expectedAci = parentState.aci
    val expectedAep = parentState.accountEntropyPool

    if (expectedAci == null || expectedAep == null) {
      Log.w(TAG, "[Next] There is no login in the flow state to confirm against. Sending the user on rather than trapping them here.")
      parentEventEmitter.navigateTo(RegistrationRoute.AddUsername)
      return
    }

    val matches = PirtchLoginCredentialEntryScreenEventHandler.matchesLogin(state, expectedAci, expectedAep)

    if (matches) {
      Log.i(TAG, "[Next] The user typed back the login they were shown.")
      parentEventEmitter.navigateTo(RegistrationRoute.AddUsername)
    } else {
      Log.w(TAG, "[Next] What the user typed doesn't match the login they were shown.")
      stateEmitter(state.copy(areCredentialsIncorrect = true))
    }
  }
}
