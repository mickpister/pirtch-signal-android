/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginmanualsave

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.pirtchlogin.RecoveryKeyGroups
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import org.pirtch.registration.RegistrationRoute
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PirtchLoginViewDetailsForManualSaveViewModelTest {

  companion object {
    private val ACI_VALUE = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
  }

  private val testDispatcher = UnconfinedTestDispatcher()

  private lateinit var viewModel: PirtchLoginViewDetailsForManualSaveViewModel

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    viewModel = PirtchLoginViewDetailsForManualSaveViewModel(
      parentState = MutableStateFlow(RegistrationFlowState()),
      parentEventEmitter = {}
    )
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `ParentStateChanged maps the credentials into display form`() = runTest(testDispatcher) {
    val aep = AccountEntropyPool.generate()
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(),
      PirtchLoginViewDetailsForManualSaveScreenEvents.ParentStateChanged(RegistrationFlowState(aci = ACI_VALUE, accountEntropyPool = aep)),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.accountId).isEqualTo("A6B28482-2E32-83D0-7F23-91360A4C2B91")
    assertThat(emittedState?.recoveryKey).isEqualTo(aep.displayValue)
    assertThat(emittedState?.recoveryKeyGroups?.groups?.size).isEqualTo(AccountEntropyPool.LENGTH / RecoveryKeyGroups.GROUP_SIZE)
  }

  @Test
  fun `BackClicked navigates back`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()

    viewModel.applyEvent(PirtchLoginViewDetailsForManualSaveState(), PirtchLoginViewDetailsForManualSaveScreenEvents.BackClicked, { parentEvents.add(it) }) {}

    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateBack)
  }

  @Test
  fun `SaveAsPdfClicked raises the do-not-share warning before saving`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsForManualSaveScreenEvents.SaveAsPdfClicked)

    assertThat(actions).isEmpty()
    assertThat(viewModel.state.value.doNotShareWarningAction).isEqualTo(PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.SAVE_AS_PDF)
  }

  @Test
  fun `acknowledging the warning after SaveAsPdfClicked launches the save as PDF flow`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsForManualSaveScreenEvents.SaveAsPdfClicked)
    viewModel.onEvent(PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningGotItClicked)

    assertThat(actions).containsExactly(PirtchLoginViewDetailsForManualSaveScreenActions.LaunchSaveAsPdf)
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }

  @Test
  fun `CopyAccountIdClicked raises the do-not-share warning before copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsForManualSaveScreenEvents.CopyAccountIdClicked)

    assertThat(actions).isEmpty()
    assertThat(viewModel.state.value.doNotShareWarningAction).isEqualTo(PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_ACCOUNT_ID)
  }

  @Test
  fun `acknowledging the warning after CopyAccountIdClicked copies the account ID to the clipboard`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(accountId = "A6B28482-2E32-83D0-7F23-91360A4C2B91", doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_ACCOUNT_ID),
      PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningGotItClicked,
      {}
    ) {}

    assertThat(actions).containsExactly(PirtchLoginViewDetailsForManualSaveScreenActions.CopyTextToClipboard("A6B28482-2E32-83D0-7F23-91360A4C2B91"))
  }

  @Test
  fun `acknowledging the warning after CopyRecoveryKeyClicked copies the recovery key to the clipboard`() = runTest(testDispatcher) {
    val recoveryKey = AccountEntropyPool.generate().displayValue
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(recoveryKey = recoveryKey, doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_RECOVERY_KEY),
      PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningGotItClicked,
      {}
    ) {}

    assertThat(actions).containsExactly(PirtchLoginViewDetailsForManualSaveScreenActions.CopyTextToClipboard(recoveryKey))
  }

  @Test
  fun `DoNotShareWarningLearnMoreClicked drops the warning and opens the help article without copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_RECOVERY_KEY),
      PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningLearnMoreClicked,
      {}
    ) { emittedState = it }

    assertThat(actions).containsExactly(PirtchLoginViewDetailsForManualSaveScreenActions.OpenDoNotShareLearnMoreArticle)
    assertThat(emittedState?.doNotShareWarningAction).isNull()
  }

  @Test
  fun `DoNotShareWarningDismissed drops the warning without copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginViewDetailsForManualSaveScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(doNotShareWarningAction = PirtchLoginViewDetailsForManualSaveState.DoNotShareWarningAction.COPY_RECOVERY_KEY),
      PirtchLoginViewDetailsForManualSaveScreenEvents.DoNotShareWarningDismissed,
      {}
    ) { emittedState = it }

    assertThat(actions).isEmpty()
    assertThat(emittedState?.doNotShareWarningAction).isNull()
  }

  @Test
  fun `ContinueClicked raises the confirm-you-saved-it sheet without navigating`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(PirtchLoginViewDetailsForManualSaveState(), PirtchLoginViewDetailsForManualSaveScreenEvents.ContinueClicked, { parentEvents.add(it) }) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(true)
    assertThat(parentEvents).isEmpty()
  }

  @Test
  fun `ConfirmSavedContinueClicked drops the sheet and moves on to confirming the login`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(showConfirmSavedSheet = true),
      PirtchLoginViewDetailsForManualSaveScreenEvents.ConfirmSavedContinueClicked,
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginManualSaveConfirmation))
  }

  @Test
  fun `ShowLoginInfoAgainClicked drops the sheet and stays put`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(
      PirtchLoginViewDetailsForManualSaveState(showConfirmSavedSheet = true),
      PirtchLoginViewDetailsForManualSaveScreenEvents.ShowLoginInfoAgainClicked,
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
    assertThat(parentEvents).isEmpty()
  }

  @Test
  fun `ConfirmSavedSheetDismissed drops the sheet`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginViewDetailsForManualSaveState? = null

    viewModel.applyEvent(PirtchLoginViewDetailsForManualSaveState(showConfirmSavedSheet = true), PirtchLoginViewDetailsForManualSaveScreenEvents.ConfirmSavedSheetDismissed, {}) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
  }
}
