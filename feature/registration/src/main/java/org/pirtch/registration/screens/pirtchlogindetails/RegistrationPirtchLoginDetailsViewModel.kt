/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogindetails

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
import kotlinx.coroutines.flow.update
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreen
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreenEvents
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsState

/**
 * View model backing [PirtchLoginViewDetailsScreen] within the registration flow.
 */
class RegistrationPirtchLoginDetailsViewModel(
  parentState: StateFlow<RegistrationFlowState>,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit
) : EventDrivenViewModel<PirtchLoginViewDetailsScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(RegistrationPirtchLoginDetailsViewModel::class)
  }

  private val _state = MutableStateFlow(
    PirtchLoginViewDetailsState(
      accountKey = parentState.value.aci?.toString()?.uppercase().orEmpty(),
      recoveryKey = parentState.value.accountEntropyPool?.displayValue.orEmpty(),
      showSaveToPasswordManagerButton = false
    )
  )
  val state: StateFlow<PirtchLoginViewDetailsState> = _state.asStateFlow()

  private val _actions = Channel<RegistrationPirtchLoginDetailsAction>(Channel.BUFFERED)
  val actions: Flow<RegistrationPirtchLoginDetailsAction> = _actions.receiveAsFlow()

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: PirtchLoginViewDetailsScreenEvents) {
    applyEvent(event, parentEventEmitter)
  }

  @VisibleForTesting
  fun applyEvent(event: PirtchLoginViewDetailsScreenEvents, parentEventEmitter: (RegistrationFlowEvent) -> Unit) {
    when (event) {
      is PirtchLoginViewDetailsScreenEvents.BackClicked -> {
        parentEventEmitter.navigateBack()
      }

      is PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerClicked,
      is PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmed,
      is PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmationDismissed -> {
        Log.w(TAG, "Saving to the password manager isn't offered during registration.")
      }

      is PirtchLoginViewDetailsScreenEvents.SaveAsPdfClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.SAVE_AS_PDF) }
      }

      is PirtchLoginViewDetailsScreenEvents.ResetRecoveryKeyClicked -> {
        Log.w(TAG, "Recovery key resets aren't offered during registration.")
      }

      is PirtchLoginViewDetailsScreenEvents.CopyAccountIdClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_ACCOUNT_ID) }
      }

      is PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_RECOVERY_KEY) }
      }

      is PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked -> {
        val state = _state.value
        _state.update { it.copy(doNotShareWarningAction = null) }
        when (state.doNotShareWarningAction) {
          PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_ACCOUNT_ID -> {
            _actions.trySend(RegistrationPirtchLoginDetailsAction.CopyTextToClipboard(state.accountKey))
          }
          PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_RECOVERY_KEY -> {
            _actions.trySend(RegistrationPirtchLoginDetailsAction.CopyTextToClipboard(state.recoveryKey))
          }
          PirtchLoginViewDetailsState.DoNotShareWarningAction.SAVE_AS_PDF -> {
            _actions.trySend(RegistrationPirtchLoginDetailsAction.LaunchSaveAsPdf)
          }
          null -> {
            Log.w(TAG, "Do-not-share warning acknowledged with nothing waiting behind it. Ignoring.")
          }
        }
      }

      is PirtchLoginViewDetailsScreenEvents.DoNotShareWarningLearnMoreClicked -> {
        _state.update { it.copy(doNotShareWarningAction = null) }
        _actions.trySend(RegistrationPirtchLoginDetailsAction.OpenDoNotShareLearnMoreArticle)
      }

      is PirtchLoginViewDetailsScreenEvents.DoNotShareWarningDismissed -> {
        _state.update { it.copy(doNotShareWarningAction = null) }
      }
    }
  }
}
