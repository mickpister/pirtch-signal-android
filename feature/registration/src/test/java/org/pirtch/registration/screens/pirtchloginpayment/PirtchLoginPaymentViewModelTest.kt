/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginpayment

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isTrue
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.pirtch.core.util.billing.BillingPurchaseState
import org.pirtch.core.util.billing.OneTimePurchase
import org.pirtch.core.util.billing.OneTimePurchaseResult
import org.pirtch.core.util.billing.PurchaseLauncher
import org.pirtch.network.api.RegistrationApiV2.CreateLoginReceiptCredentialError
import org.pirtch.registration.RegisteredAccountData
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationRepository
import org.pirtch.registration.RegistrationRoute
import org.pirtch.registration.PirtchLoginPriceResult
import org.pirtch.registration.PirtchLoginPurchaseResult
import org.pirtch.registration.PirtchLoginPurchaseStep

@OptIn(ExperimentalCoroutinesApi::class)
class PirtchLoginPaymentViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher()

  private lateinit var mockRepository: RegistrationRepository
  private lateinit var parentEventEmitter: (RegistrationFlowEvent) -> Unit
  private lateinit var viewModel: PirtchLoginPaymentViewModel

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    mockRepository = mockk(relaxed = true)
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.Available
    parentEventEmitter = {}
    viewModel = PirtchLoginPaymentViewModel(
      repository = mockRepository,
      parentEventEmitter = parentEventEmitter
    )
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun TestScope.collectActions(): List<PirtchLoginPaymentScreenActions> {
    val actions = mutableListOf<PirtchLoginPaymentScreenActions>()
    backgroundScope.launch(testDispatcher) { viewModel.actions.collect { actions.add(it) } }
    return actions
  }

  private fun collectParentEvents(): Pair<List<RegistrationFlowEvent>, (RegistrationFlowEvent) -> Unit> {
    val events = mutableListOf<RegistrationFlowEvent>()
    return events to { event: RegistrationFlowEvent -> events.add(event) }
  }

  private fun createViewModel(emitter: (RegistrationFlowEvent) -> Unit = parentEventEmitter): PirtchLoginPaymentViewModel {
    clearMocks(mockRepository, answers = false)
    return PirtchLoginPaymentViewModel(repository = mockRepository, parentEventEmitter = emitter)
  }

  private suspend fun applyEvent(state: PirtchLoginPaymentState, event: PirtchLoginPaymentScreenEvents, emitter: (RegistrationFlowEvent) -> Unit = parentEventEmitter): PirtchLoginPaymentState {
    var result = state
    viewModel.applyEvent(state, event, emitter) { result = it }
    return result
  }

  @Test
  fun `LearnMoreClicked emits an action to open the learn more article`() = runTest(testDispatcher) {
    val actions = collectActions()

    viewModel.applyEvent(PirtchLoginPaymentState(), PirtchLoginPaymentScreenEvents.LearnMoreClicked, parentEventEmitter) {}

    assertThat(actions).containsExactly(PirtchLoginPaymentScreenActions.OpenLearnMoreArticle)
  }

  @Test
  fun `PaymentUnavailableLearnMoreClicked emits an action to open the payment unavailable article`() = runTest(testDispatcher) {
    val actions = collectActions()

    viewModel.applyEvent(PirtchLoginPaymentState(), PirtchLoginPaymentScreenEvents.PaymentUnavailableLearnMoreClicked, parentEventEmitter) {}

    assertThat(actions).containsExactly(PirtchLoginPaymentScreenActions.OpenPaymentUnavailableArticle)
  }

  @Test
  fun `Initialize loads the price from the billing library`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Available("$1.99")
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false

    val state = createViewModel().state.value

    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$1.99"))
    assertThat(state.hasUnredeemedPurchase).isFalse()
  }

  @Test
  fun `Initialize marks the purchase unavailable when there is no price`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Unavailable
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false

    val state = createViewModel().state.value

    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.Unavailable)
  }

  @Test
  fun `Initialize disables the purchase option and skips the price lookup when purchases can never happen here`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.PurchasesUnavailable
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Available("$1.99")
    val state = createViewModel().state.value

    assertThat(state.isPurchaseOptionEnabled).isFalse()
    assertThat(state.selectedOption).isEqualTo(PirtchLoginPaymentState.Option.ExistingLogin)
    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.Unavailable)
    assertThat(state.dialogs.paymentUnavailable).isTrue()
    coVerify(exactly = 0) { mockRepository.getPirtchLoginPrice() }
  }

  @Test
  fun `Initialize keeps the purchase option enabled without Play billing when a purchase is already paid for`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.PurchasesUnavailable
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns true

    val state = createViewModel().state.value

    assertThat(state.isPurchaseOptionEnabled).isTrue()
    assertThat(state.selectedOption).isEqualTo(PirtchLoginPaymentState.Option.Purchase)
  }

  @Test
  fun `Initialize explains the problem and skips the price lookup when Google Play cannot take a payment`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.ServiceMissing
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false
    val state = createViewModel().state.value

    assertThat(state.paymentAvailability).isEqualTo(PaymentAvailability.ServiceMissing)
    assertThat(state.dialogs.paymentUnavailable).isTrue()
    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.TransientError)
    assertThat(state.isPurchaseOptionEnabled).isTrue()
    coVerify(exactly = 0) { mockRepository.getPirtchLoginPrice() }
  }

  @Test
  fun `ContinueClicked explains the problem instead of starting a purchase Google Play cannot take`() = runTest(testDispatcher) {
    val actions = collectActions()

    val state = applyEvent(
      PirtchLoginPaymentState(
        price = PirtchLoginPaymentState.Price.TransientError,
        paymentAvailability = PaymentAvailability.NotSignedIn
      ),
      PirtchLoginPaymentScreenEvents.ContinueClicked
    )

    assertThat(state.dialogs.paymentUnavailable).isTrue()
    assertThat(state.showSpinner).isFalse()
    assertThat(actions).isEmpty()
    coVerify(exactly = 0) { mockRepository.startOrCompletePirtchLoginPurchase() }
  }

  @Test
  fun `PriceRetryClicked explains the problem again when Google Play still cannot take a payment`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.ServiceUpdating
    val viewModel = createViewModel()
    viewModel.onEvent(PirtchLoginPaymentScreenEvents.PaymentUnavailableDialogDismissed)

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.PriceRetryClicked)

    val state = viewModel.state.value

    assertThat(state.paymentAvailability).isEqualTo(PaymentAvailability.ServiceUpdating)
    assertThat(state.dialogs.paymentUnavailable).isTrue()
    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.TransientError)
    coVerify(exactly = 0) { mockRepository.getPirtchLoginPrice() }
  }

  @Test
  fun `Foregrounded loads the price once the user has fixed Google Play`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.ServiceUpdating
    val viewModel = createViewModel()
    assertThat(viewModel.state.value.dialogs.paymentUnavailable).isTrue()

    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.Available
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Available("$1.99")
    viewModel.onEvent(PirtchLoginPaymentScreenEvents.Foregrounded)

    val state = viewModel.state.value

    assertThat(state.paymentAvailability).isEqualTo(PaymentAvailability.Available)
    assertThat(state.dialogs.paymentUnavailable).isFalse()
    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$1.99"))
  }

  @Test
  fun `Foregrounded leaves a dismissed dialog dismissed when nothing changed`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPaymentAvailability() } returns PaymentAvailability.ServiceInvalid
    val viewModel = createViewModel()
    viewModel.onEvent(PirtchLoginPaymentScreenEvents.PaymentUnavailableDialogDismissed)

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.Foregrounded)

    val state = viewModel.state.value

    assertThat(state.dialogs.paymentUnavailable).isFalse()
    coVerify(exactly = 0) { mockRepository.getPirtchLoginPrice() }
  }

  @Test
  fun `MakeGooglePlayServicesAvailableClicked asks the UI layer to fix Google Play services`() = runTest(testDispatcher) {
    val actions = collectActions()

    val state = applyEvent(
      PirtchLoginPaymentState(
        paymentAvailability = PaymentAvailability.ServiceMissing,
        dialogs = PirtchLoginPaymentState.Dialogs(paymentUnavailable = true)
      ),
      PirtchLoginPaymentScreenEvents.MakeGooglePlayServicesAvailableClicked
    )

    assertThat(actions).containsExactly(PirtchLoginPaymentScreenActions.MakeGooglePlayServicesAvailable)
    assertThat(state.dialogs.paymentUnavailable).isFalse()
  }

  @Test
  fun `OpenPlayStoreClicked asks the UI layer to open the Play Store`() = runTest(testDispatcher) {
    val actions = collectActions()

    val state = applyEvent(
      PirtchLoginPaymentState(
        paymentAvailability = PaymentAvailability.NotSignedIn,
        dialogs = PirtchLoginPaymentState.Dialogs(paymentUnavailable = true)
      ),
      PirtchLoginPaymentScreenEvents.OpenPlayStoreClicked
    )

    assertThat(actions).containsExactly(PirtchLoginPaymentScreenActions.OpenPlayStore)
    assertThat(state.dialogs.paymentUnavailable).isFalse()
  }

  @Test
  fun `OptionSelected ignores the purchase option when it cannot be acted on`() = runTest(testDispatcher) {
    val state = applyEvent(
      PirtchLoginPaymentState(
        paymentAvailability = PaymentAvailability.ServiceInvalid,
        selectedOption = PirtchLoginPaymentState.Option.ExistingLogin
      ),
      PirtchLoginPaymentScreenEvents.OptionSelected(PirtchLoginPaymentState.Option.Purchase)
    )

    assertThat(state.selectedOption).isEqualTo(PirtchLoginPaymentState.Option.ExistingLogin)
  }

  @Test
  fun `Initialize offers a retry when the price lookup fails transiently`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.TransientError
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false

    val state = createViewModel().state.value

    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.TransientError)
    assertThat(state.isActionEnabled).isFalse()
  }

  @Test
  fun `PriceRetryClicked re-fetches the price and recovers`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.TransientError
    val viewModel = createViewModel()

    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Available("$1.99")
    viewModel.onEvent(PirtchLoginPaymentScreenEvents.PriceRetryClicked)

    val state = viewModel.state.value

    assertThat(state.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$1.99"))
    assertThat(state.isActionEnabled).isTrue()
  }

  @Test
  fun `a failed price lookup does not block logging in with an existing login`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.TransientError
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false

    val viewModel = createViewModel()
    viewModel.onEvent(PirtchLoginPaymentScreenEvents.OptionSelected(PirtchLoginPaymentState.Option.ExistingLogin))

    assertThat(viewModel.state.value.isActionEnabled).isTrue()
  }

  @Test
  fun `a price lookup that is still loading does not block continuing with an existing login`() = runTest(testDispatcher) {
    val price = CompletableDeferred<PirtchLoginPriceResult>()
    coEvery { mockRepository.getPirtchLoginPrice() } coAnswers { price.await() }
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns false
    val (events, emitter) = collectParentEvents()
    val viewModel = createViewModel(emitter)

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.OptionSelected(PirtchLoginPaymentState.Option.ExistingLogin))

    assertThat(viewModel.state.value.price).isEqualTo(PirtchLoginPaymentState.Price.Loading)
    assertThat(viewModel.state.value.isActionEnabled).isTrue()

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.ContinueClicked)

    assertThat(events).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginCredentialEntry(), false))

    price.complete(PirtchLoginPriceResult.Available("$1.99"))

    assertThat(viewModel.state.value.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$1.99"))
    assertThat(viewModel.state.value.selectedOption).isEqualTo(PirtchLoginPaymentState.Option.ExistingLogin)
  }

  @Test
  fun `Foregrounded does not start a second lookup while one is in flight`() = runTest(testDispatcher) {
    val price = CompletableDeferred<PirtchLoginPriceResult>()
    coEvery { mockRepository.getPirtchLoginPrice() } coAnswers { price.await() }
    val viewModel = createViewModel()

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.Foregrounded)

    coVerify(exactly = 1) { mockRepository.getPaymentAvailability() }

    price.complete(PirtchLoginPriceResult.Available("$1.99"))

    assertThat(viewModel.state.value.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$1.99"))
  }

  @Test
  fun `PriceRetryClicked replaces a lookup that is still in flight`() = runTest(testDispatcher) {
    val stalePrice = CompletableDeferred<PirtchLoginPriceResult>()
    var calls = 0
    coEvery { mockRepository.getPirtchLoginPrice() } coAnswers {
      calls++
      if (calls == 1) {
        stalePrice.await()
      } else {
        PirtchLoginPriceResult.Available("$2.99")
      }
    }
    val viewModel = createViewModel()

    viewModel.onEvent(PirtchLoginPaymentScreenEvents.PriceRetryClicked)
    stalePrice.complete(PirtchLoginPriceResult.Available("$1.99"))

    assertThat(viewModel.state.value.price).isEqualTo(PirtchLoginPaymentState.Price.Available("$2.99"))
  }

  @Test
  fun `Initialize surfaces a purchase that was paid for but never redeemed`() = runTest(testDispatcher) {
    coEvery { mockRepository.getPirtchLoginPrice() } returns PirtchLoginPriceResult.Available("$1.99")
    coEvery { mockRepository.hasUnredeemedPirtchLoginPurchase() } returns true

    val state = createViewModel().state.value

    assertThat(state.hasUnredeemedPurchase).isTrue()
  }

  @Test
  fun `ContinueClicked on the existing login option navigates to credential entry`() = runTest(testDispatcher) {
    val (events, emitter) = collectParentEvents()

    applyEvent(
      PirtchLoginPaymentState(selectedOption = PirtchLoginPaymentState.Option.ExistingLogin),
      PirtchLoginPaymentScreenEvents.ContinueClicked,
      emitter
    )

    assertThat(events).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginCredentialEntry(), false))
    coVerify(exactly = 0) { mockRepository.startOrCompletePirtchLoginPurchase() }
  }

  @Test
  fun `ContinueClicked on the purchase option asks the UI layer to launch the sheet`() = runTest(testDispatcher) {
    val launcher = PurchaseLauncher { OneTimePurchaseResult.UserCancelled }
    coEvery { mockRepository.startOrCompletePirtchLoginPurchase() } returns PirtchLoginPurchaseStep.LaunchRequired(launcher)
    val actions = collectActions()

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99")),
      PirtchLoginPaymentScreenEvents.ContinueClicked
    )

    assertThat(actions).containsExactly(PirtchLoginPaymentScreenActions.LaunchPurchaseFlow(launcher))
    // The spinner stays up while the sheet is open; PurchaseFlowCompleted clears it.
    assertThat(state.showSpinner).isTrue()
  }

  @Test
  fun `ContinueClicked applies a step that finished without needing a launch`() = runTest(testDispatcher) {
    coEvery { mockRepository.startOrCompletePirtchLoginPurchase() } returns
      PirtchLoginPurchaseStep.Finished(PirtchLoginPurchaseResult.PurchaseUnavailable)
    val actions = collectActions()

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99")),
      PirtchLoginPaymentScreenEvents.ContinueClicked
    )

    assertThat(actions).isEmpty()
    assertThat(state.dialogs.purchaseUnavailable).isTrue()
    assertThat(state.showSpinner).isFalse()
  }

  @Test
  fun `PurchaseFlowCompleted registers the account and navigates on success`() = runTest(testDispatcher) {
    val account = mockk<RegisteredAccountData>(relaxed = true)
    val purchaseResult = OneTimePurchaseResult.Success(OneTimePurchase("token", BillingPurchaseState.PURCHASED))
    coEvery { mockRepository.completePirtchLoginPurchase(purchaseResult) } returns PirtchLoginPurchaseResult.Registered(account)
    val (events, emitter) = collectParentEvents()

    applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99"), showSpinner = true),
      PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(purchaseResult),
      emitter
    )

    coVerify(exactly = 1) { mockRepository.completePirtchLoginPurchase(purchaseResult) }
    assertThat(events.last()).isEqualTo(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginInfo, false))
  }

  @Test
  fun `PurchaseFlowCompleted leaves the state alone when the user cancels the purchase`() = runTest(testDispatcher) {
    coEvery { mockRepository.completePirtchLoginPurchase(any()) } returns PirtchLoginPurchaseResult.Cancelled

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99"), showSpinner = true),
      PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(OneTimePurchaseResult.UserCancelled)
    )

    assertThat(state.dialogs).isEqualTo(PirtchLoginPaymentState.Dialogs())
    assertThat(state.showSpinner).isFalse()
  }

  @Test
  fun `PurchaseFlowCompleted remembers the purchase when payment has not settled`() = runTest(testDispatcher) {
    coEvery { mockRepository.completePirtchLoginPurchase(any()) } returns PirtchLoginPurchaseResult.PurchasePending

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99")),
      PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(OneTimePurchaseResult.GenericError)
    )

    assertThat(state.hasUnredeemedPurchase).isTrue()
    assertThat(state.dialogs.purchasePending).isTrue()
  }

  @Test
  fun `PurchaseFlowCompleted keeps the purchase around when the service will not redeem it`() = runTest(testDispatcher) {
    coEvery { mockRepository.completePirtchLoginPurchase(any()) } returns
      PirtchLoginPurchaseResult.RedemptionFailed(CreateLoginReceiptCredentialError.PurchaseNotFound)

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99")),
      PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(OneTimePurchaseResult.GenericError)
    )

    assertThat(state.hasUnredeemedPurchase).isTrue()
    assertThat(state.dialogs.purchaseFailed).isTrue()
  }

  @Test
  fun `PurchaseFlowCompleted reports an unavailable purchase, which is what a missing activity becomes`() = runTest(testDispatcher) {
    coEvery { mockRepository.completePirtchLoginPurchase(OneTimePurchaseResult.Unavailable) } returns
      PirtchLoginPurchaseResult.PurchaseUnavailable

    val state = applyEvent(
      PirtchLoginPaymentState(price = PirtchLoginPaymentState.Price.Available("$1.99")),
      PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(OneTimePurchaseResult.Unavailable)
    )

    assertThat(state.dialogs.purchaseUnavailable).isTrue()
  }
}
