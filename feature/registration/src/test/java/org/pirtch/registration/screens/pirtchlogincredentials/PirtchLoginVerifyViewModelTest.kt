/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.registration.screens.aepentry.AepInput
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PirtchLoginVerifyViewModelTest {

  companion object {
    private val ACI_VALUE = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
    private const val RAW_ACCOUNT_ID = "a6b284822e3283d07f2391360a4c2b91"
  }

  private val testDispatcher = UnconfinedTestDispatcher()

  private val aep = AccountEntropyPool.generate()

  private lateinit var viewModel: PirtchLoginVerifyViewModel

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    viewModel = PirtchLoginVerifyViewModel(expectedAci = ACI_VALUE, expectedAep = aep)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `the screen starts in verify mode`() {
    assertThat(viewModel.state.value.mode).isEqualTo(PirtchLoginCredentialEntryState.Mode.Verify)
  }

  @Test
  fun `NextClicked with the account's login verifies it`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()

    viewModel.applyEvent(matchingState(), PirtchLoginCredentialEntryScreenEvents.NextClicked, { actions.add(it) }) {}

    assertThat(actions).containsExactly(PirtchLoginVerifyActions.Verified)
  }

  @Test
  fun `NextClicked with a mistyped recovery key flags both fields and stays put`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()
    var emittedState: PirtchLoginCredentialEntryState? = null
    val state = matchingState().copy(recoveryKey = AepInput.from(AccountEntropyPool.generate().displayValue))

    viewModel.applyEvent(state, PirtchLoginCredentialEntryScreenEvents.NextClicked, { actions.add(it) }) { emittedState = it }

    assertThat(emittedState?.areCredentialsIncorrect).isEqualTo(true)
    assertThat(actions).isEmpty()
  }

  @Test
  fun `NextClicked with a mistyped account ID flags both fields and stays put`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()
    var emittedState: PirtchLoginCredentialEntryState? = null
    val state = matchingState().copy(accountId = "a6b284822e3283d07f2391360a4c2b92")

    viewModel.applyEvent(state, PirtchLoginCredentialEntryScreenEvents.NextClicked, { actions.add(it) }) { emittedState = it }

    assertThat(emittedState?.areCredentialsIncorrect).isEqualTo(true)
    assertThat(actions).isEmpty()
  }

  @Test
  fun `a password manager credential that matches verifies straight away`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()

    viewModel.applyEvent(
      PirtchLoginCredentialEntryState(mode = PirtchLoginCredentialEntryState.Mode.Verify),
      PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected(accountId = RAW_ACCOUNT_ID, recoveryKey = aep.displayValue),
      { actions.add(it) }
    ) {}

    assertThat(actions).containsExactly(PirtchLoginVerifyActions.Verified)
  }

  @Test
  fun `a password manager credential that doesn't match flags both fields`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()
    var emittedState: PirtchLoginCredentialEntryState? = null

    viewModel.applyEvent(
      PirtchLoginCredentialEntryState(mode = PirtchLoginCredentialEntryState.Mode.Verify),
      PirtchLoginCredentialEntryScreenEvents.PasswordManagerCredentialSelected(accountId = RAW_ACCOUNT_ID, recoveryKey = AccountEntropyPool.generate().displayValue),
      { actions.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.areCredentialsIncorrect).isEqualTo(true)
    assertThat(actions).isEmpty()
  }

  @Test
  fun `BackClicked closes the screen`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()

    viewModel.applyEvent(matchingState(), PirtchLoginCredentialEntryScreenEvents.BackClicked, { actions.add(it) }) {}

    assertThat(actions).containsExactly(PirtchLoginVerifyActions.Close)
  }

  @Test
  fun `NeedHelpClicked opens the help article`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginVerifyActions>()

    viewModel.applyEvent(matchingState(), PirtchLoginCredentialEntryScreenEvents.NeedHelpClicked, { actions.add(it) }) {}

    assertThat(actions).containsExactly(PirtchLoginVerifyActions.OpenNeedHelpArticle)
  }

  @Test
  fun `AccountIdChanged clears the mismatch flag`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginCredentialEntryState? = null
    val state = matchingState().copy(areCredentialsIncorrect = true)

    viewModel.applyEvent(state, PirtchLoginCredentialEntryScreenEvents.AccountIdChanged(RAW_ACCOUNT_ID), {}) { emittedState = it }

    assertThat(emittedState?.areCredentialsIncorrect).isEqualTo(false)
  }

  private fun matchingState(): PirtchLoginCredentialEntryState {
    return PirtchLoginCredentialEntryState(
      mode = PirtchLoginCredentialEntryState.Mode.Verify,
      accountId = RAW_ACCOUNT_ID,
      recoveryKey = AepInput.from(aep.displayValue)
    )
  }
}
