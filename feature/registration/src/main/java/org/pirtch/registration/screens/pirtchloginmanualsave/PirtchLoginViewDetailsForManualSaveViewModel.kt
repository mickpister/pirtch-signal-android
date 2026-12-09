/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginmanualsave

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
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import org.pirtch.registration.RegistrationRoute
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.registration.screens.util.navigateTo

/**
 * View model for [PirtchLoginViewDetailsForManualSaveScreen].
 */
class PirtchLoginViewDetailsForManualSaveViewModel(
  parentState: StateFlow<RegistrationFlowState>,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit
) : EventDrivenViewModel<PirtchLoginViewDetailsForManualSaveScreenEvents>(TAG, shouldLogEvents = false) {

  companion object {
    private val TAG = Log.tag(PirtchLoginViewDetailsForManualSaveViewModel::class)
  }

  private val _state = MutableStateFlow(PirtchLoginViewDetailsForManualSaveState())
  val state: StateFlow<PirtchLoginViewDetailsForManualSaveState> = _state.asStateFlow()

  private val _actions = Channel<PirtchLoginViewDetailsForManualSaveScreenActions>(Channel.BUFFERED)
  val actions: Flow<PirtchLoginViewDetailsForManualSaveScreenActions> = _actions.receiveAsFlow()

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)

    parentState
      .onEach { onEvent(PirtchLoginViewDetailsForManualSaveScreenEvents.ParentStateChanged(it)) }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: PirtchLoginViewDetailsForManualSaveScreenEvents) {
    applyEvent(_state.value, event, parentEventEmitter) { _state.value = it }
  }

  @VisibleForTesting
  fun applyEvent(
    state: PirtchLoginViewDetailsForManualSaveState,
    event: PirtchLoginViewDetailsForManualSaveScreenEvents,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginViewDetailsForManualSaveState) -> Unit
  ) {
    when (event) {
      is PirtchLoginViewDetailsForManualSaveScreenEvents.ParentStateChanged -> {
        stateEmitter(
          state.copy(
            accountId = event.parentState.aci?.toString()?.uppercase().orEmpty(),
            recoveryKey = event.parentState.accountEntropyPool?.displayValue.orEmpty()
          )
        )
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.BackClicked -> {
        parentEventEmitter.navigateBack()
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.CopyAccountIdClicked -> {
        stateEmitter(state.copy(doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_ACCOUNT_ID))
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.CopyRecoveryKeyClicked -> {
        stateEmitter(state.copy(doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_RECOVERY_KEY))
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.SaveAsPdfClicked -> {
        stateEmitter(state.copy(doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.SAVE_AS_PDF))
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningGotItClicked -> {
        stateEmitter(state.copy(doNotShareWarningAction = null))
        when (state.doNotShareWarningAction) {
          PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_ACCOUNT_ID -> {
            _actions.trySend(PirtchLoginViewDetailsForManualSaveScreenActions.CopyTextToClipboard(state.accountId))
          }
          PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_RECOVERY_KEY -> {
            _actions.trySend(PirtchLoginViewDetailsForManualSaveScreenActions.CopyTextToClipboard(state.recoveryKey))
          }
          PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.SAVE_AS_PDF -> {
            _actions.trySend(PirtchLoginViewDetailsForManualSaveScreenActions.LaunchSaveAsPdf)
          }
          null -> {
            Log.w(TAG, "Do-not-share warning acknowledged with nothing waiting behind it. Ignoring.")
          }
        }
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningLearnMoreClicked -> {
        stateEmitter(state.copy(doNotShareWarningAction = null))
        _actions.trySend(PirtchLoginViewDetailsForManualSaveScreenActions.OpenDoNotShareLearnMoreArticle)
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningDismissed -> {
        stateEmitter(state.copy(doNotShareWarningAction = null))
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.ContinueClicked -> {
        stateEmitter(state.copy(showConfirmSavedSheet = true))
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.ConfirmSavedContinueClicked -> {
        stateEmitter(state.copy(showConfirmSavedSheet = false))
        parentEventEmitter.navigateTo(RegistrationRoute.PirtchLoginManualSaveConfirmation)
      }

      is PirtchLoginViewDetailsForManualSaveScreenEvents.ShowLoginInfoAgainClicked,
      is PirtchLoginViewDetailsForManualSaveScreenEvents.ConfirmSavedSheetDismissed -> {
        stateEmitter(state.copy(showConfirmSavedSheet = false))
      }
    }
  }
}
