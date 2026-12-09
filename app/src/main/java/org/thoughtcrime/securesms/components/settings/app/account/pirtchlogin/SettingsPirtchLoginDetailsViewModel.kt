/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.pirtch.appsettings.routes.AppSettingsNavigationEvent
import org.pirtch.appsettings.routes.AppSettingsRoute
import org.pirtch.appsettings.routes.navigateBack
import org.pirtch.appsettings.routes.navigateTo
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreenEvents
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsState

/**
 * Drives the screen that shows the user the account and recovery keys that make up their Pirtch Login, reached from
 * account settings.
 *
 * @param showResetRecoveryKeyButton True if the option to reset the recovery key should be offered in the UI.
 * @param isPasswordManagerAvailable False if the device has no password manager, which leaves the save button showing
 *   but styled as disabled.
 * @param isGooglePasswordManagerDefault True if saves are likely to land in Google Password Manager, which gets its own
 *   confirmation.
 */
class SettingsPirtchLoginDetailsViewModel(
  private val parentEventEmitter: (AppSettingsNavigationEvent) -> Unit,
  private val repository: PirtchLoginViewDetailsRepository = PirtchLoginViewDetailsRepository(),
  showResetRecoveryKeyButton: Boolean = false,
  isPasswordManagerAvailable: Boolean = true,
  isGooglePasswordManagerDefault: Boolean = false
) : EventDrivenViewModel<SettingsPirtchLoginDetailsEvent>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(SettingsPirtchLoginDetailsViewModel::class)
  }

  private val _state = MutableStateFlow(
    PirtchLoginViewDetailsState(
      accountKey = repository.getAci()?.toString()?.uppercase().orEmpty(),
      recoveryKey = repository.getAccountEntropyPool()?.displayValue.orEmpty(),
      isPasswordManagerAvailable = isPasswordManagerAvailable,
      isGooglePasswordManagerDefault = isGooglePasswordManagerDefault,
      showResetRecoveryKeyButton = showResetRecoveryKeyButton,
      resetRecoveryKeyButtonLoading = showResetRecoveryKeyButton
    )
  )
  private val _resetRecoveryKeyState = MutableStateFlow(ResetRecoveryKeyState(areBackupsEnabled = repository.areBackupsEnabled()))
  private val _snackbar = MutableStateFlow<SettingsPirtchLoginDetailsSnackbar>(SettingsPirtchLoginDetailsSnackbar.None)
  private val _actions = Channel<PirtchLoginViewDetailsAction>(Channel.BUFFERED)

  val state: StateFlow<PirtchLoginViewDetailsState> = _state.asStateFlow()
  val resetRecoveryKeyState: StateFlow<ResetRecoveryKeyState> = _resetRecoveryKeyState.asStateFlow()
  val snackbar: StateFlow<SettingsPirtchLoginDetailsSnackbar> = _snackbar.asStateFlow()
  val actions: Flow<PirtchLoginViewDetailsAction> = _actions.receiveAsFlow()

  init {
    if (showResetRecoveryKeyButton) {
      refreshResetLimit()
    }
  }

  override suspend fun processEvent(event: SettingsPirtchLoginDetailsEvent) {
    when (event) {
      is SettingsPirtchLoginDetailsEvent.Screen -> {
        processScreenEvent(event.event)
      }

      SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyConfirmed -> {
        if (repository.isOptimizedStorageEnabled()) {
          _resetRecoveryKeyState.update { it.copy(dialog = ResetRecoveryKeyState.Dialog.DOWNLOAD_MEDIA) }
        } else {
          _resetRecoveryKeyState.update { it.copy(dialog = ResetRecoveryKeyState.Dialog.NONE) }
          parentEventEmitter.navigateTo(AppSettingsRoute.BackupsRoute.DisplayKey(startWithKeyRotation = true))
        }
      }

      SettingsPirtchLoginDetailsEvent.TurnOffOptimizedStorageClicked -> {
        repository.turnOffOptimizedStorageAndDownloadMedia()
        _resetRecoveryKeyState.update { it.copy(dialog = ResetRecoveryKeyState.Dialog.NONE) }
        parentEventEmitter.navigateBack()
      }

      SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyDismissed -> {
        _resetRecoveryKeyState.update { it.copy(dialog = ResetRecoveryKeyState.Dialog.NONE) }
      }

      SettingsPirtchLoginDetailsEvent.RecoveryKeyRotated -> {
        _state.update {
          it.copy(
            accountKey = repository.getAci()?.toString()?.uppercase().orEmpty(),
            recoveryKey = repository.getAccountEntropyPool()?.displayValue.orEmpty(),
            resetRecoveryKeyButtonLoading = it.showResetRecoveryKeyButton
          )
        }
        _resetRecoveryKeyState.update { it.copy(hasResetPermitsRemaining = null) }
        refreshResetLimit()
      }

      is SettingsPirtchLoginDetailsEvent.SaveAsPdfFailed -> {
        _snackbar.value = SettingsPirtchLoginDetailsSnackbar.SaveAsPdfFailed(event.messageRes)
      }

      SettingsPirtchLoginDetailsEvent.SnackbarDismissed -> {
        _snackbar.value = SettingsPirtchLoginDetailsSnackbar.None
      }
    }
  }

  private suspend fun processScreenEvent(event: PirtchLoginViewDetailsScreenEvents) {
    when (event) {
      PirtchLoginViewDetailsScreenEvents.BackClicked -> {
        parentEventEmitter.navigateBack()
      }
      PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerClicked -> {
        if (_state.value.isPasswordManagerAvailable) {
          _state.update { it.copy(showSaveToPasswordManagerConfirmation = true) }
        } else {
          _snackbar.value = SettingsPirtchLoginDetailsSnackbar.NoPasswordManagerAvailable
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
        _resetRecoveryKeyState.update {
          when (it.hasResetPermitsRemaining) {
            true -> it.copy(dialog = ResetRecoveryKeyState.Dialog.CONFIRMATION)
            false -> it.copy(dialog = ResetRecoveryKeyState.Dialog.KEY_LIMIT_REACHED)
            null -> {
              Log.w(TAG, "Reset clicked before the limit was known. Ignoring.")
              it
            }
          }
        }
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

  private fun refreshResetLimit() {
    viewModelScope.launch {
      val canReset = repository.canResetRecoveryKey()
      _resetRecoveryKeyState.update { it.copy(hasResetPermitsRemaining = canReset) }
      _state.update { it.copy(resetRecoveryKeyButtonLoading = false) }
    }
  }
}
