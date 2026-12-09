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
import org.signal.libsignal.net.RequestResult
import org.pirtch.network.api.RegistrationApiV2.RegisterAccountError
import org.pirtch.registration.NetworkController
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationRepository
import org.pirtch.registration.RegistrationRoute
import org.pirtch.registration.RestoreDecision
import org.pirtch.registration.screens.aepentry.AepInput
import org.pirtch.registration.screens.shared.AccountIdError
import org.pirtch.registration.screens.shared.AccountIdFormat
import org.pirtch.registration.screens.twofactorselection.TwoFactorMethod
import org.pirtch.registration.screens.twofactorselection.WebAuthnParameters
import org.pirtch.registration.screens.twofactorselection.toAuthenticationRoute
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.registration.screens.util.navigateTo

/**
 * View model for [PirtchLoginCredentialEntryScreen], where a user who already owns a Pirtch Login types in both halves
 * of it and gets logged back in.
 */
class PirtchLoginCredentialEntryViewModel(
  private val repository: RegistrationRepository,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit,
  private val arePasskeysSupported: Boolean,
  prefilledAccountId: String? = null
) : EventDrivenViewModel<PirtchLoginCredentialEntryScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(PirtchLoginCredentialEntryViewModel::class)
  }

  private val _state = MutableStateFlow(
    PirtchLoginCredentialEntryState(
      accountId = prefilledAccountId ?: "",
      isAccountIdPrefilled = !prefilledAccountId.isNullOrEmpty()
    )
  )
  val state: StateFlow<PirtchLoginCredentialEntryState> = _state.asStateFlow()

  private val _actions = Channel<PirtchLoginCredentialEntryScreenActions>(Channel.BUFFERED)
  val actions: Flow<PirtchLoginCredentialEntryScreenActions> = _actions.receiveAsFlow()

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)
  }

  override suspend fun processEvent(event: PirtchLoginCredentialEntryScreenEvents) {
    applyEvent(_state.value, event, parentEventEmitter) { _state.value = it }
  }

  @VisibleForTesting
  suspend fun applyEvent(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    when (event) {
      is PirtchLoginCredentialEntryScreenEvents.BackClicked -> {
        parentEventEmitter.navigateBack()
      }

      is PirtchLoginCredentialEntryScreenEvents.AccountIdChanged,
      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyChanged,
      is PirtchLoginCredentialEntryScreenEvents.RecoveryKeyVisibilityToggled,
      is PirtchLoginCredentialEntryScreenEvents.DismissError -> {
        stateEmitter(PirtchLoginCredentialEntryScreenEventHandler.applyEvent(state, event))
      }

      is PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected -> {
        applyPasswordManagerCredentialSelected(state, event, parentEventEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.NeedHelpClicked -> {
        _actions.trySend(PirtchLoginCredentialEntryScreenActions.OpenNeedHelpArticle)
      }

      is PirtchLoginCredentialEntryScreenEvents.ShowLoginInfoAgainClicked -> {
        error("There is no 'show login info again' button in ${PirtchLoginCredentialEntryState.Mode.Login} mode, so this event can't happen.")
      }

      is PirtchLoginCredentialEntryScreenEvents.NextClicked -> {
        applyNextClicked(state, parentEventEmitter, stateEmitter)
      }

      is PirtchLoginCredentialEntryScreenEvents.TwoFactorCodeEntered -> {
        if (state.isNextEnabled) {
          applyNextClicked(state, parentEventEmitter, stateEmitter, totp = event.code.toIntOrNull())
        } else {
          Log.w(TAG, "[TwoFactorCodeEntered] Got a two-factor code, but the login on screen is no longer submittable. Leaving the user on the credential screen to re-enter it.")
        }
      }

      is PirtchLoginCredentialEntryScreenEvents.PasskeyAssertionReceived -> {
        if (state.isNextEnabled) {
          applyNextClicked(state, parentEventEmitter, stateEmitter, webAuthnResponse = event.responseJson)
        } else {
          Log.w(TAG, "[PasskeyAssertionReceived] Got a passkey assertion, but the login on screen is no longer submittable. Leaving the user on the credential screen to re-enter it.")
        }
      }
    }
  }

  /**
   * Fills both halves of the login with what the password manager handed back, then submits it right away if the pair
   * is complete so the user doesn't have to tap the next button themselves.
   */
  private suspend fun applyPasswordManagerCredentialSelected(
    state: PirtchLoginCredentialEntryState,
    event: PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val accountId = AccountIdFormat.normalizeAndTruncate(event.accountId).ifEmpty { state.accountId }
    val filledState = state.copy(
      accountId = accountId,
      accountIdError = AccountIdFormat.validate(accountId),
      isAccountIdPrefilled = false,
      recoveryKey = AepInput.from(event.recoveryKey),
      areCredentialsIncorrect = false
    )

    stateEmitter(filledState)

    if (filledState.isNextEnabled) {
      Log.i(TAG, "[CredentialSelected] The password manager supplied a complete login. Submitting it.")
      applyNextClicked(filledState, parentEventEmitter, stateEmitter)
    } else {
      Log.w(TAG, "[CredentialSelected] The password manager supplied a login we can't submit as-is. Leaving it in the fields for the user to fix.")
    }
  }

  /**
   * Submits the login currently on screen. Callers are expected to have checked [PirtchLoginCredentialEntryState.isNextEnabled]
   * first, but the incomplete cases are handled rather than asserted: a two-factor code can arrive from the TOTP screen
   * long after this view model was recreated with empty fields (e.g. after process death), so an incomplete login here is
   * something to log and drop, not a crash.
   */
  private suspend fun applyNextClicked(
    state: PirtchLoginCredentialEntryState,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit,
    totp: Int? = null,
    webAuthnResponse: String? = null
  ) {
    val aci = AccountIdFormat.toAciOrNull(state.accountId)
    if (aci == null) {
      Log.w(TAG, "[Next] The entered account ID isn't a valid ACI.")
      stateEmitter(state.copy(accountIdError = AccountIdError.Invalid))
      return
    }

    if (!state.recoveryKey.isValid) {
      Log.w(TAG, "[Next] The recovery key on screen isn't complete, so there is nothing to submit.")
      return
    }

    val aep = AccountEntropyPool(state.recoveryKey.normalized)

    stateEmitter(state.copy(isLoggingIn = true))
    parentEventEmitter(RegistrationFlowEvent.UserSuppliedAepSubmitted(aep))

    Log.i(TAG, "[Next] Attempting to log in to ${aci.logString()} with the RRP derived from the entered recovery key. totp: ${totp != null}, passkey: ${webAuthnResponse != null}")

    attemptToLogIn(state, aci, aep, totp, webAuthnResponse, provideRegistrationLock = false, parentEventEmitter, stateEmitter)
  }

  private suspend fun attemptToLogIn(
    inputState: PirtchLoginCredentialEntryState,
    aci: ACI,
    aep: AccountEntropyPool,
    totp: Int?,
    webAuthnResponse: String?,
    provideRegistrationLock: Boolean,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginCredentialEntryState) -> Unit
  ) {
    val masterKey = aep.deriveMasterKey()
    val recoveryPassword = masterKey.deriveRegistrationRecoveryPassword()
    val registrationLock = masterKey.deriveRegistrationLock().takeIf { provideRegistrationLock }

    val result = repository.reRegisterAccountWithoutPhoneNumber(
      aci = aci,
      recoveryPassword = recoveryPassword,
      aep = aep,
      registrationLock = registrationLock,
      totp = totp,
      webAuthnResponse = webAuthnResponse
    )

    when (result) {
      is RequestResult.Success -> {
        Log.i(TAG, "[Next] Successfully logged back in without a phone number.")
        val (response, keyMaterial, registeredAci) = result.result

        parentEventEmitter(RegistrationFlowEvent.Registered(registeredAci, keyMaterial.accountEntropyPool, response.storageCapable, phoneNumberless = response.e164 == null))

        if (response.reregistration) {
          val hasRemoteBackup = hasRemoteBackup(aep)

          Log.i(TAG, "[Next] Reclaimed an existing account. Letting the user choose how to restore it. hasRemoteBackup: $hasRemoteBackup")
          stateEmitter(inputState.copy(isLoggingIn = false))
          parentEventEmitter.navigateTo(RegistrationRoute.ArchiveRestoreSelection.forPostRegisterWithKnownAep(aep, hasRemoteBackup))
        } else {
          Log.i(TAG, "[Next] The service reports a brand new account, so there is nothing to restore. Finishing up.")
          repository.setRestoreDecision(RestoreDecision.NEW_ACCOUNT)
          repository.restoreAccountRecord()
          stateEmitter(inputState.copy(isLoggingIn = false))
          parentEventEmitter(RegistrationFlowEvent.RegistrationComplete)
        }
      }
      is RequestResult.NonSuccess -> {
        when (val error = result.error) {
          is RegisterAccountError.RegistrationRecoveryPasswordIncorrect -> {
            Log.w(TAG, "[Next] RRP incorrect. Either the account ID or the recovery key is wrong. Message: ${error.message}")
            stateEmitter(inputState.copy(isLoggingIn = false, areCredentialsIncorrect = true))
          }
          is RegisterAccountError.RegistrationLock -> {
            // An account with no phone number can't have a registration lock enabled in the first place, and the only
            // PIN that could clear one is behind a phone number we don't have. There is nothing to fall back to.
            check(!provideRegistrationLock) { "[Next] Still registration locked after providing the reglock derived from the recovery key. A phone-numberless account cannot be registration locked!" }

            Log.w(TAG, "[Next] Registration locked. Retrying with the reglock token derived from the recovery key.")
            attemptToLogIn(inputState, aci, aep, totp, webAuthnResponse, provideRegistrationLock = true, parentEventEmitter, stateEmitter)
          }
          is RegisterAccountError.RateLimited -> {
            Log.w(TAG, "[Next] Rate limited (retryAfter: ${error.retryAfter}).")
            stateEmitter(inputState.copy(isLoggingIn = false, loginError = PirtchLoginError.RateLimited))
          }
          is RegisterAccountError.SessionNotFoundOrNotVerified -> {
            error("[Next] Session not found or not verified. This should not happen with RRP-based registration.")
          }
          is RegisterAccountError.DeviceTransferPossible -> {
            error("[Next] Device transfer possible. This should not happen with RRP-based registration.")
          }
          is RegisterAccountError.TwoFactorRequired -> {
            val passkeyParameters = if (arePasskeysSupported) {
              error.data.webAuthnParameters?.let { WebAuthnParameters.from(it) }
            } else {
              null
            }

            val methods = buildList {
              if (passkeyParameters != null) add(TwoFactorMethod.Passkey(passkeyParameters))
              if (error.data.hasTotpKey) add(TwoFactorMethod.AuthenticatorApp)
            }

            if (methods.isEmpty()) {
              Log.w(TAG, "[Next] A second factor is required, but the service named none this device can offer. passkeysSupported: $arePasskeysSupported, hasTotpKey: ${error.data.hasTotpKey}")
              stateEmitter(inputState.copy(isLoggingIn = false, loginError = PirtchLoginError.UnknownError))
              return
            }

            val route = methods.toAuthenticationRoute()

            Log.w(TAG, "[Next] A second factor is required. Sending the user to $route.")
            stateEmitter(inputState.copy(isLoggingIn = false))
            parentEventEmitter.navigateTo(route)
          }
          is RegisterAccountError.InvalidRequest,
          is RegisterAccountError.InvalidReceiptCredentialPresentation,
          RegisterAccountError.PostQuantumRatchetRequired -> {
            Log.w(TAG, "[Next] Unexpected registration error: $error")
            stateEmitter(inputState.copy(isLoggingIn = false, loginError = PirtchLoginError.UnknownError))
          }
        }
      }
      is RequestResult.RetryableNetworkError -> {
        Log.w(TAG, "[Next] Network error.", result.networkError)
        stateEmitter(inputState.copy(isLoggingIn = false, loginError = PirtchLoginError.NetworkError))
      }
      is RequestResult.ApplicationError -> {
        Log.w(TAG, "[Next] Application error.", result.cause)
        stateEmitter(inputState.copy(isLoggingIn = false, loginError = PirtchLoginError.UnknownError))
      }
    }
  }

  private suspend fun hasRemoteBackup(aep: AccountEntropyPool): Boolean {
    val result = repository.getAndMaybeHealRemoteBackupInfo(aep)

    return when {
      result is RequestResult.Success -> true
      result is RequestResult.NonSuccess && result.error is NetworkController.GetBackupInfoError.NoBackup -> false
      else -> {
        Log.w(TAG, "[hasRemoteBackup] Could not determine whether a remote backup exists ($result). Offering it anyway.")
        true
      }
    }
  }
}
