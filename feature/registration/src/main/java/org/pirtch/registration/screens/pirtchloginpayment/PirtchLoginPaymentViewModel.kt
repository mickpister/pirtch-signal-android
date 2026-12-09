/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginpayment

import androidx.annotation.VisibleForTesting
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.pirtch.core.ui.compose.EventDrivenViewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.network.api.RegistrationApiV2.RegisterAccountError
import org.pirtch.registration.PirtchLoginPriceResult
import org.pirtch.registration.PirtchLoginPurchaseResult
import org.pirtch.registration.PirtchLoginPurchaseStep
import org.pirtch.registration.ReceiptCredentialResult
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationRepository
import org.pirtch.registration.RegistrationRoute
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.registration.screens.util.navigateTo
import org.signal.libsignal.net.RequestResult

class PirtchLoginPaymentViewModel(
  private val repository: RegistrationRepository,
  private val parentEventEmitter: (RegistrationFlowEvent) -> Unit
) : EventDrivenViewModel<PirtchLoginPaymentScreenEvents>(TAG, shouldLogEvents = true) {

  companion object {
    private val TAG = Log.tag(PirtchLoginPaymentViewModel::class)
  }

  private val _state = MutableStateFlow(PirtchLoginPaymentState(showManualReceiptCredentialEntry = repository.isDebugBuild))
  val state: StateFlow<PirtchLoginPaymentState> = _state.asStateFlow()

  private val _actions = Channel<PirtchLoginPaymentScreenActions>(Channel.BUFFERED)
  val actions: Flow<PirtchLoginPaymentScreenActions> = _actions.receiveAsFlow()

  private var paymentInfoJob: Job? = null

  init {
    _state
      .onEach { Log.d(TAG, "[State] $it") }
      .launchIn(viewModelScope)

    onEvent(PirtchLoginPaymentScreenEvents.Initialize)
  }

  override suspend fun processEvent(event: PirtchLoginPaymentScreenEvents) {
    applyEvent(_state.value, event, parentEventEmitter) { _state.value = it }
  }

  @VisibleForTesting
  suspend fun applyEvent(
    state: PirtchLoginPaymentState,
    event: PirtchLoginPaymentScreenEvents,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit,
    stateEmitter: (PirtchLoginPaymentState) -> Unit
  ) {
    when (event) {
      is PirtchLoginPaymentScreenEvents.Initialize -> {
        paymentInfoJob = viewModelScope.launch {
          val hasUnredeemedPurchase = repository.hasUnredeemedPirtchLoginPurchase()
          if (hasUnredeemedPurchase) {
            Log.i(TAG, "[Initialize] The user already has a Pirtch Login purchase that was never redeemed.")
          }
          onEvent(PirtchLoginPaymentScreenEvents.UnredeemedPurchaseLoaded(hasUnredeemedPurchase))
          onEvent(loadPaymentInfo(repository.getPaymentAvailability()))
        }
      }

      is PirtchLoginPaymentScreenEvents.UnredeemedPurchaseLoaded -> {
        stateEmitter(state.copy(hasUnredeemedPurchase = event.hasUnredeemedPurchase))
      }

      is PirtchLoginPaymentScreenEvents.PaymentInfoLoading -> {
        stateEmitter(
          state.copy(
            price = PirtchLoginPaymentState.Price.Loading,
            paymentAvailability = event.paymentAvailability,
            dialogs = state.dialogs.copy(paymentUnavailable = false)
          )
        )
      }

      is PirtchLoginPaymentScreenEvents.PaymentInfoLoaded -> {
        val updated = state.copy(
          price = event.price,
          paymentAvailability = event.paymentAvailability,
          dialogs = state.dialogs.copy(paymentUnavailable = !event.paymentAvailability.isAvailable)
        )

        stateEmitter(
          if (updated.isPurchaseOptionEnabled) {
            updated
          } else {
            updated.copy(selectedOption = PirtchLoginPaymentState.Option.ExistingLogin)
          }
        )
      }

      is PirtchLoginPaymentScreenEvents.PriceRetryClicked -> {
        stateEmitter(state.copy(price = PirtchLoginPaymentState.Price.Loading))

        paymentInfoJob?.cancel()
        paymentInfoJob = viewModelScope.launch {
          onEvent(loadPaymentInfo(repository.getPaymentAvailability()))
        }
      }

      is PirtchLoginPaymentScreenEvents.Foregrounded -> {
        if (paymentInfoJob?.isActive == true) {
          return
        }

        val previousAvailability = state.paymentAvailability
        paymentInfoJob = viewModelScope.launch {
          val availability = repository.getPaymentAvailability()

          if (availability != previousAvailability) {
            Log.i(TAG, "[Foregrounded] Google Play availability changed from $previousAvailability to $availability.")
            if (availability.isAvailable) {
              onEvent(PirtchLoginPaymentScreenEvents.PaymentInfoLoading(availability))
            }
            onEvent(loadPaymentInfo(availability))
          }
        }
      }

      is PirtchLoginPaymentScreenEvents.BackClicked -> {
        parentEventEmitter.navigateBack()
      }

      is PirtchLoginPaymentScreenEvents.LearnMoreClicked -> {
        _actions.trySend(PirtchLoginPaymentScreenActions.OpenLearnMoreArticle)
      }

      is PirtchLoginPaymentScreenEvents.PaymentUnavailableLearnMoreClicked -> {
        _actions.trySend(PirtchLoginPaymentScreenActions.OpenPaymentUnavailableArticle)
      }

      is PirtchLoginPaymentScreenEvents.OptionSelected -> {
        if (event.option == PirtchLoginPaymentState.Option.Purchase && !state.isPurchaseOptionEnabled) {
          Log.w(TAG, "[OptionSelected] Ignoring a purchase selection that cannot be acted on.")
        } else {
          stateEmitter(state.copy(selectedOption = event.option))
        }
      }

      is PirtchLoginPaymentScreenEvents.ManualReceiptCredentialChanged -> {
        stateEmitter(state.copy(manualReceiptCredential = event.value))
      }

      is PirtchLoginPaymentScreenEvents.ContinueClicked -> {
        if (state.manualReceiptCredential.isNotBlank) {
          var localState = state.copy(showSpinner = true)
          stateEmitter(localState)
          localState = applyManualReceiptCredentialSubmitted(localState, parentEventEmitter)
          stateEmitter(localState.copy(showSpinner = false))
        } else if (state.selectedOption == PirtchLoginPaymentState.Option.ExistingLogin) {
          parentEventEmitter.navigateTo(RegistrationRoute.PirtchLoginCredentialEntry())
        } else if (!state.paymentAvailability.isAvailable) {
          Log.w(TAG, "[ContinueClicked] Google Play cannot take a payment: ${state.paymentAvailability}. Explaining rather than starting a purchase.")
          stateEmitter(state.copy(dialogs = state.dialogs.copy(paymentUnavailable = true)))
        } else {
          val localState = state.copy(showSpinner = true)
          stateEmitter(localState)

          when (val step = repository.startOrCompletePirtchLoginPurchase()) {
            is PirtchLoginPurchaseStep.LaunchRequired -> {
              // The spinner stays up: PurchaseFlowCompleted clears it once the sheet the UI layer opens resolves.
              _actions.trySend(PirtchLoginPaymentScreenActions.LaunchPurchaseFlow(step.launcher))
            }
            is PirtchLoginPurchaseStep.Finished -> {
              stateEmitter(applyPurchaseResult(localState, step.result, parentEventEmitter).copy(showSpinner = false))
            }
          }
        }
      }

      is PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted -> {
        val result = repository.completePirtchLoginPurchase(event.result)
        stateEmitter(applyPurchaseResult(state, result, parentEventEmitter).copy(showSpinner = false))
      }

      is PirtchLoginPaymentScreenEvents.NetworkErrorDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(networkError = false)))
      }

      is PirtchLoginPaymentScreenEvents.UnknownErrorDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(unknownError = false)))
      }

      is PirtchLoginPaymentScreenEvents.PurchaseFailedDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(purchaseFailed = false)))
      }

      is PirtchLoginPaymentScreenEvents.PurchaseUnavailableDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(purchaseUnavailable = false)))
      }

      is PirtchLoginPaymentScreenEvents.PurchasePendingDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(purchasePending = false)))
      }

      is PirtchLoginPaymentScreenEvents.InvalidReceiptCredentialDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(invalidReceiptCredential = false)))
      }

      is PirtchLoginPaymentScreenEvents.MakeGooglePlayServicesAvailableClicked -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(paymentUnavailable = false)))
        _actions.trySend(PirtchLoginPaymentScreenActions.MakeGooglePlayServicesAvailable)
      }

      is PirtchLoginPaymentScreenEvents.OpenPlayStoreClicked -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(paymentUnavailable = false)))
        _actions.trySend(PirtchLoginPaymentScreenActions.OpenPlayStore)
      }

      is PirtchLoginPaymentScreenEvents.PaymentUnavailableDialogDismissed -> {
        stateEmitter(state.copy(dialogs = state.dialogs.copy(paymentUnavailable = false)))
      }
    }
  }

  private suspend fun loadPaymentInfo(availability: PaymentAvailability): PirtchLoginPaymentScreenEvents.PaymentInfoLoaded {
    val price = when {
      availability.isAvailable -> loadPrice()
      availability.isTerminal -> {
        Log.w(TAG, "[loadPaymentInfo] Google Play can never take a payment here ($availability). Offering an existing login only.")
        PirtchLoginPaymentState.Price.Unavailable
      }
      else -> {
        Log.w(TAG, "[loadPaymentInfo] Google Play cannot take a payment ($availability), so there is no price to show yet.")
        PirtchLoginPaymentState.Price.TransientError
      }
    }

    return PirtchLoginPaymentScreenEvents.PaymentInfoLoaded(availability, price)
  }

  private suspend fun loadPrice(): PirtchLoginPaymentState.Price {
    return when (val result = repository.getPirtchLoginPrice()) {
      is PirtchLoginPriceResult.Available -> PirtchLoginPaymentState.Price.Available(result.formattedPrice)
      PirtchLoginPriceResult.Unavailable -> {
        Log.w(TAG, "[loadPrice] A Pirtch Login cannot be bought here. An earlier log says why.")
        PirtchLoginPaymentState.Price.Unavailable
      }
      PirtchLoginPriceResult.TransientError -> {
        Log.w(TAG, "[loadPrice] Could not determine a Pirtch Login price. Offering a retry.")
        PirtchLoginPaymentState.Price.TransientError
      }
    }
  }

  /** Folds the outcome of a Pirtch Login purchase into the state, navigating onward when it registered an account. */
  private fun applyPurchaseResult(
    state: PirtchLoginPaymentState,
    result: PirtchLoginPurchaseResult,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit
  ): PirtchLoginPaymentState {
    return when (result) {
      is PirtchLoginPurchaseResult.Registered -> {
        Log.i(TAG, "[Purchase] Successfully registered without a phone number.")
        val (response, keyMaterial, aci) = result.account

        parentEventEmitter(RegistrationFlowEvent.Registered(aci, keyMaterial.accountEntropyPool, response.storageCapable, phoneNumberless = response.e164 == null))
        parentEventEmitter.navigateTo(RegistrationRoute.PirtchLoginInfo)
        state.copy(hasUnredeemedPurchase = false)
      }
      PirtchLoginPurchaseResult.PurchasePending -> {
        Log.i(TAG, "[Purchase] The payment has not settled yet.")
        state.copy(hasUnredeemedPurchase = true, dialogs = state.dialogs.copy(purchasePending = true))
      }
      PirtchLoginPurchaseResult.Cancelled -> {
        Log.i(TAG, "[Purchase] The user cancelled.")
        state
      }
      PirtchLoginPurchaseResult.PurchaseUnavailable -> {
        Log.w(TAG, "[Purchase] Google Play cannot sell the product on this device.")
        state.copy(dialogs = state.dialogs.copy(purchaseUnavailable = true))
      }
      PirtchLoginPurchaseResult.PurchaseFailed -> {
        Log.w(TAG, "[Purchase] Google Play could not complete the purchase.")
        state.copy(dialogs = state.dialogs.copy(purchaseFailed = true))
      }
      is PirtchLoginPurchaseResult.RedemptionFailed -> {
        Log.w(TAG, "[Purchase] The service would not redeem the purchase: ${result.error}")
        state.copy(hasUnredeemedPurchase = true, dialogs = state.dialogs.copy(purchaseFailed = true))
      }
      is PirtchLoginPurchaseResult.RegistrationFailed -> {
        Log.w(TAG, "[Purchase] Failed to register with the purchase: ${result.error}")
        state.copy(hasUnredeemedPurchase = true, dialogs = state.dialogs.copy(unknownError = true))
      }
      PirtchLoginPurchaseResult.NetworkError -> {
        Log.w(TAG, "[Purchase] Network error during the purchase.")
        state.copy(dialogs = state.dialogs.copy(networkError = true))
      }
      PirtchLoginPurchaseResult.UnknownError -> {
        Log.w(TAG, "[Purchase] Unknown error during the purchase.")
        state.copy(dialogs = state.dialogs.copy(unknownError = true))
      }
    }
  }

  /**
   * Redeems the manually-pasted receipt credential by building its presentation and registering a numberless account
   * with it, bypassing the purchase flow entirely.
   */
  private suspend fun applyManualReceiptCredentialSubmitted(
    state: PirtchLoginPaymentState,
    parentEventEmitter: (RegistrationFlowEvent) -> Unit
  ): PirtchLoginPaymentState {
    val credential = state.manualReceiptCredential.decodeOrNull()
    if (credential == null) {
      Log.w(TAG, "[ManualReceipt] The pasted value could not be parsed as a receipt credential.")
      return state.copy(dialogs = state.dialogs.copy(invalidReceiptCredential = true))
    }

    val presentation = when (val built = repository.createReceiptCredentialPresentation(credential)) {
      is ReceiptCredentialResult.Success -> built.value
      ReceiptCredentialResult.VerificationFailed -> {
        Log.w(TAG, "[ManualReceipt] The pasted credential was not issued by this environment's service.")
        return state.copy(dialogs = state.dialogs.copy(invalidReceiptCredential = true))
      }
    }

    return when (val result = repository.registerAccountWithoutPhoneNumber(presentation)) {
      is RequestResult.Success -> {
        Log.i(TAG, "[ManualReceipt] Successfully registered without a phone number.")
        val (response, keyMaterial, aci) = result.result

        parentEventEmitter(RegistrationFlowEvent.Registered(aci, keyMaterial.accountEntropyPool, response.storageCapable, phoneNumberless = response.e164 == null))
        parentEventEmitter.navigateTo(RegistrationRoute.PirtchLoginInfo)
        state
      }
      is RequestResult.NonSuccess -> {
        when (val error = result.error) {
          is RegisterAccountError.InvalidReceiptCredentialPresentation -> {
            Log.w(TAG, "[ManualReceipt] The service rejected the receipt credential presentation. Message: ${error.message}")
            state.copy(dialogs = state.dialogs.copy(invalidReceiptCredential = true))
          }
          is RegisterAccountError.DeviceTransferPossible -> {
            Log.w(TAG, "[ManualReceipt] Got told a device transfer is possible despite asking to skip it.")
            state.copy(dialogs = state.dialogs.copy(unknownError = true))
          }
          is RegisterAccountError.InvalidRequest -> {
            Log.w(TAG, "[ManualReceipt] Invalid request. Message: ${error.message}")
            state.copy(dialogs = state.dialogs.copy(unknownError = true))
          }
          is RegisterAccountError.RateLimited -> {
            Log.w(TAG, "[ManualReceipt] Rate limited (retryAfter: ${error.retryAfter}).")
            state.copy(dialogs = state.dialogs.copy(unknownError = true))
          }
          else -> {
            Log.w(TAG, "[ManualReceipt] Unexpected registration error for a numberless registration: $error")
            state.copy(dialogs = state.dialogs.copy(unknownError = true))
          }
        }
      }
      is RequestResult.RetryableNetworkError -> {
        Log.w(TAG, "[ManualReceipt] Network error.", result.networkError)
        state.copy(dialogs = state.dialogs.copy(networkError = true))
      }
      is RequestResult.ApplicationError -> {
        Log.w(TAG, "[ManualReceipt] Application error.", result.cause)
        state.copy(dialogs = state.dialogs.copy(unknownError = true))
      }
    }
  }
}
