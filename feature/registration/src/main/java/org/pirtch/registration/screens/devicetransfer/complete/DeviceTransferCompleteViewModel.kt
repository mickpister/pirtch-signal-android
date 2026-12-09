/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.devicetransfer.complete

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationRepository
import org.pirtch.registration.RestoreDecision

class DeviceTransferCompleteViewModel(
  private val repository: RegistrationRepository,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit
) : EventDrivenViewModel<DeviceTransferCompleteScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(DeviceTransferCompleteViewModel::class)
  }

  private val _state = MutableStateFlow(DeviceTransferCompleteState())
  val state: StateFlow<DeviceTransferCompleteState> = _state

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: DeviceTransferCompleteScreenEvents) {
    applyEvent(state.value, event, parentEventEmitter, repository) { _state.value = it }
  }

  @VisibleForTesting
  suspend fun applyEvent(
    state: DeviceTransferCompleteState,
    event: DeviceTransferCompleteScreenEvents,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    repository: RegistrationRepository,
    stateEmitter: (DeviceTransferCompleteState) -> Unit
  ) {
    when (event) {
      DeviceTransferCompleteScreenEvents.ContinueClicked -> {
        repository.setRestoreDecision(RestoreDecision.COMPLETED)
        repository.restoreAccountRecord()
        parentEventEmitter(RegistrationFlowEvent.RegistrationComplete)
      }
    }
  }
}
