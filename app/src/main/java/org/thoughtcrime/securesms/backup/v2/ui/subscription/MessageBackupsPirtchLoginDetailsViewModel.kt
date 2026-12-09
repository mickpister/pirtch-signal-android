/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.ui.subscription

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreen
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreenEvents
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsState
import org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin.PirtchLoginViewDetailsAction
import org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin.PirtchLoginViewDetailsRepository

/**
 * Backs [PirtchLoginViewDetailsScreen] within the backup setup flow, where the credentials are only ever shown and
 * saved. Resets belong to account settings.
 */
class MessageBackupsPirtchLoginDetailsViewModel(
  repository: PirtchLoginViewDetailsRepository = PirtchLoginViewDetailsRepository(),
  isPasswordManagerAvailable: Boolean = true,
  isGooglePasswordManagerDefault: Boolean = false
) : EventDrivenViewModel<PirtchLoginViewDetailsScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(MessageBackupsPirtchLoginDetailsViewModel::class)
  }

  private val _state = MutableStateFlow(
    PirtchLoginViewDetailsState(
      accountKey = repository.getAci()?.toString()?.uppercase().orEmpty(),
      recoveryKey = repository.getAccountEntropyPool()?.displayValue.orEmpty(),
      isPasswordManagerAvailable = isPasswordManagerAvailable,
      isGooglePasswordManagerDefault = isGooglePasswordManagerDefault
    )
  )
  private val _actions = Channel<PirtchLoginViewDetailsAction>(Channel.BUFFERED)

  val state: StateFlow<PirtchLoginViewDetailsState> = _state.asStateFlow()
  val actions: Flow<PirtchLoginViewDetailsAction> = _actions.receiveAsFlow()

  override suspend fun processEvent(event: PirtchLoginViewDetailsScreenEvents) {
    when (event) {
      PirtchLoginViewDetailsScreenEvents.BackClicked -> {
        _actions.send(PirtchLoginViewDetailsAction.NavigateBack)
      }
      PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerClicked -> {
        if (_state.value.isPasswordManagerAvailable) {
          _state.update { it.copy(showSaveToPasswordManagerConfirmation = true) }
        } else {
          _actions.send(PirtchLoginViewDetailsAction.ShowNoPasswordManagerAvailable)
        }
      }
      PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmed -> {
        _state.update { it.copy(showSaveToPasswordManagerConfirmation = false) }
        _actions.send(PirtchLoginViewDetailsAction.LaunchSaveToPasswordManager)
      }
      PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmationDismissed -> {
        _state.update { it.copy(showSaveToPasswordManagerConfirmation = false) }
      }
      PirtchLoginViewDetailsScreenEvents.SaveAsPdfClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.SAVE_AS_PDF) }
      }
      PirtchLoginViewDetailsScreenEvents.ResetRecoveryKeyClicked -> {
        Log.w(TAG, "Recovery key resets aren't offered during backup setup.")
      }
      PirtchLoginViewDetailsScreenEvents.CopyAccountIdClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_ACCOUNT_ID) }
      }
      PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked -> {
        _state.update { it.copy(doNotShareWarningAction = PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_RECOVERY_KEY) }
      }
      PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked -> {
        val state = _state.value
        _state.update { it.copy(doNotShareWarningAction = null) }
        when (state.doNotShareWarningAction) {
          PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_ACCOUNT_ID -> {
            _actions.send(PirtchLoginViewDetailsAction.CopyTextToClipboard(state.accountKey))
          }
          PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_RECOVERY_KEY -> {
            _actions.send(PirtchLoginViewDetailsAction.CopyTextToClipboard(state.recoveryKey))
          }
          PirtchLoginViewDetailsState.DoNotShareWarningAction.SAVE_AS_PDF -> {
            _actions.send(PirtchLoginViewDetailsAction.LaunchSaveAsPdf)
          }
          null -> {
            Log.w(TAG, "Do-not-share warning acknowledged with nothing waiting behind it. Ignoring.")
          }
        }
      }
      PirtchLoginViewDetailsScreenEvents.DoNotShareWarningLearnMoreClicked -> {
        _state.update { it.copy(doNotShareWarningAction = null) }
        _actions.send(PirtchLoginViewDetailsAction.OpenDoNotShareLearnMoreArticle)
      }
      PirtchLoginViewDetailsScreenEvents.DoNotShareWarningDismissed -> {
        _state.update { it.copy(doNotShareWarningAction = null) }
      }
    }
  }
}
