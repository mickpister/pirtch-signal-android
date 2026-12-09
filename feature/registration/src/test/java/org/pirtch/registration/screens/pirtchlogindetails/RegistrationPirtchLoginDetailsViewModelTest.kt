/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogindetails

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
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
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreenEvents
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsState
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class RegistrationPirtchLoginDetailsViewModelTest {

  private val testDispatcher = UnconfinedTestDispatcher()

  private lateinit var viewModel: RegistrationPirtchLoginDetailsViewModel

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    viewModel = RegistrationPirtchLoginDetailsViewModel(
      parentState = MutableStateFlow(RegistrationFlowState()),
      parentEventEmitter = {}
    )
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `initial state maps the parent credentials into display form`() {
    val aci = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
    val aep = AccountEntropyPool.generate()

    val viewModel = RegistrationPirtchLoginDetailsViewModel(
      parentState = MutableStateFlow(RegistrationFlowState(aci = aci, accountEntropyPool = aep)),
      parentEventEmitter = {}
    )

    assertThat(viewModel.state.value.accountKey).isEqualTo("A6B28482-2E32-83D0-7F23-91360A4C2B91")
    assertThat(viewModel.state.value.recoveryKey).isEqualTo(aep.displayValue)
    assertThat(viewModel.state.value.showSaveToPasswordManagerButton).isFalse()
  }

  @Test
  fun `BackClicked navigates back`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()

    viewModel.applyEvent(PirtchLoginViewDetailsScreenEvents.BackClicked) { parentEvents.add(it) }

    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateBack)
  }

  @Test
  fun `SaveToPasswordManagerClicked produces no action`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerClicked)

    assertThat(actions).isEmpty()
  }

  @Test
  fun `SaveAsPdfClicked raises the do-not-share warning before saving`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.SaveAsPdfClicked)

    assertThat(actions).isEmpty()
    assertThat(viewModel.state.value.doNotShareWarningAction).isEqualTo(PirtchLoginViewDetailsState.DoNotShareWarningAction.SAVE_AS_PDF)
  }

  @Test
  fun `acknowledging the warning after SaveAsPdfClicked launches the save as PDF flow`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.SaveAsPdfClicked)
    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked)

    assertThat(actions).containsExactly(RegistrationPirtchLoginDetailsAction.LaunchSaveAsPdf)
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }

  @Test
  fun `ResetRecoveryKeyClicked produces no action`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.ResetRecoveryKeyClicked)

    assertThat(actions).isEmpty()
  }

  @Test
  fun `CopyAccountIdClicked raises the do-not-share warning before copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.CopyAccountIdClicked)

    assertThat(actions).isEmpty()
    assertThat(viewModel.state.value.doNotShareWarningAction).isEqualTo(PirtchLoginViewDetailsState.DoNotShareWarningAction.COPY_ACCOUNT_ID)
  }

  @Test
  fun `acknowledging the warning after CopyAccountIdClicked copies the account key to the clipboard`() = runTest(testDispatcher) {
    val aci = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
    val viewModel = RegistrationPirtchLoginDetailsViewModel(
      parentState = MutableStateFlow(RegistrationFlowState(aci = aci, accountEntropyPool = AccountEntropyPool.generate())),
      parentEventEmitter = {}
    )
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.CopyAccountIdClicked)
    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked)

    assertThat(actions).containsExactly(RegistrationPirtchLoginDetailsAction.CopyTextToClipboard("A6B28482-2E32-83D0-7F23-91360A4C2B91"))
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }

  @Test
  fun `acknowledging the warning after CopyRecoveryKeyClicked copies the recovery key to the clipboard`() = runTest(testDispatcher) {
    val aep = AccountEntropyPool.generate()
    val viewModel = RegistrationPirtchLoginDetailsViewModel(
      parentState = MutableStateFlow(RegistrationFlowState(aci = ACI.from(UUID.randomUUID()), accountEntropyPool = aep)),
      parentEventEmitter = {}
    )
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked)
    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked)

    assertThat(actions).containsExactly(RegistrationPirtchLoginDetailsAction.CopyTextToClipboard(aep.displayValue))
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }

  @Test
  fun `DoNotShareWarningLearnMoreClicked drops the warning and opens the help article without copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked)
    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningLearnMoreClicked)

    assertThat(actions).containsExactly(RegistrationPirtchLoginDetailsAction.OpenDoNotShareLearnMoreArticle)
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }

  @Test
  fun `DoNotShareWarningDismissed drops the warning without copying`() = runTest(testDispatcher) {
    val actions = mutableListOf<RegistrationPirtchLoginDetailsAction>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked)
    viewModel.onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningDismissed)

    assertThat(actions).isEmpty()
    assertThat(viewModel.state.value.doNotShareWarningAction).isNull()
  }
}
