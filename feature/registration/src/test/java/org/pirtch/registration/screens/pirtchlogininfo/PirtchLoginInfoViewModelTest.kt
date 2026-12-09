/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogininfo

import assertk.assertThat
import assertk.assertions.containsExactly
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import io.mockk.mockk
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
import org.pirtch.passwordmanager.CredentialManagerError
import org.pirtch.passwordmanager.CredentialManagerResult
import org.pirtch.passwordmanager.UsernamePasswordCredential
import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationFlowState
import org.pirtch.registration.RegistrationRepository
import org.pirtch.registration.RegistrationRoute
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class PirtchLoginInfoViewModelTest {

  companion object {
    private val ACI_VALUE = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
    private const val ACCOUNT_ID = "A6B28482-2E32-83D0-7F23-91360A4C2B91"
  }

  private val testDispatcher = UnconfinedTestDispatcher()

  private lateinit var mockRepository: RegistrationRepository
  private lateinit var parentEventEmitter: (RegistrationFlowEvent) -> Unit
  private lateinit var aep: AccountEntropyPool
  private lateinit var viewModel: PirtchLoginInfoViewModel

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    mockRepository = mockk(relaxed = true)
    parentEventEmitter = {}
    aep = AccountEntropyPool.generate()
    viewModel = PirtchLoginInfoViewModel(
      repository = mockRepository,
      parentState = MutableStateFlow(RegistrationFlowState(aci = ACI_VALUE, accountEntropyPool = aep)),
      parentEventEmitter = parentEventEmitter,
      isPasswordManagerAvailable = true,
      isGooglePasswordManagerDefault = false
    )
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `ParentStateChanged populates the credentials from the parent state`() = runTest(testDispatcher) {
    val aci = ACI.from(UUID.randomUUID())
    val aep = AccountEntropyPool.generate()
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(),
      PirtchLoginInfoScreenEvents.ParentStateChanged(RegistrationFlowState(aci = aci, accountEntropyPool = aep)),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.aci).isEqualTo(aci)
    assertThat(emittedState?.aep).isEqualTo(aep)
  }

  @Test
  fun `ViewDetailsClicked advances to the view details screen`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()

    viewModel.applyEvent(PirtchLoginInfoState(), PirtchLoginInfoScreenEvents.ViewDetailsClicked, { parentEvents.add(it) }) {}

    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginViewDetails))
  }

  @Test
  fun `SaveToPasswordManagerConfirmed without a login in the flow state shows the unknown error dialog`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(PirtchLoginInfoState(isPasswordManagerAvailable = true), PirtchLoginInfoScreenEvents.SaveToPasswordManagerConfirmed, {}) { emittedState = it }

    assertThat(emittedState?.dialogs?.unknownError).isEqualTo(true)
    assertThat(emittedState?.showSpinner).isEqualTo(false)
  }

  @Test
  fun `SaveToPasswordManagerClicked without a password manager tells the user there isn't one`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(PirtchLoginInfoState(isPasswordManagerAvailable = false), PirtchLoginInfoScreenEvents.SaveToPasswordManagerClicked, {}) { emittedState = it }

    assertThat(actions).containsExactly(PirtchLoginInfoScreenActions.ShowNoPasswordManagerAvailable)
    assertThat(emittedState).isEqualTo(null)
  }

  @Test
  fun `SaveToPasswordManagerClicked asks the user to confirm the save`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(aci = ACI_VALUE, aep = aep, isPasswordManagerAvailable = true),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerClicked,
      {}
    ) { emittedState = it }

    assertThat(actions).isEmpty()
    assertThat(emittedState?.dialogs?.saveToPasswordManagerConfirmation).isEqualTo(true)
  }

  @Test
  fun `SaveToPasswordManagerConfirmed hands the login to the password manager`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(
        aci = ACI_VALUE,
        aep = aep,
        isPasswordManagerAvailable = true,
        dialogs = PirtchLoginInfoState.Dialogs(saveToPasswordManagerConfirmation = true)
      ),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerConfirmed,
      {}
    ) { emittedState = it }

    assertThat(actions).containsExactly(PirtchLoginInfoScreenActions.SaveToPasswordManager(accountId = ACCOUNT_ID, recoveryKey = aep.displayValue))
    assertThat(emittedState?.dialogs?.saveToPasswordManagerConfirmation).isEqualTo(false)
    assertThat(emittedState?.showSpinner).isEqualTo(true)
  }

  @Test
  fun `SaveToPasswordManagerConfirmationDismissed hides the confirmation without saving`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(dialogs = PirtchLoginInfoState.Dialogs(saveToPasswordManagerConfirmation = true)),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerConfirmationDismissed,
      {}
    ) { emittedState = it }

    assertThat(actions).isEmpty()
    assertThat(emittedState?.dialogs?.saveToPasswordManagerConfirmation).isEqualTo(false)
  }

  @Test
  fun `a successful save raises the confirm-you-saved-it sheet`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(showSpinner = true),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerResult.Success),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(true)
    assertThat(emittedState?.showSpinner).isEqualTo(false)
  }

  @Test
  fun `a canceled save leaves the user where they are`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(showSpinner = true),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerResult.UserCanceled),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
    assertThat(emittedState?.showSpinner).isEqualTo(false)
    assertThat(emittedState?.dialogs).isEqualTo(PirtchLoginInfoState.Dialogs())
  }

  @Test
  fun `an interrupted save is retried once and then given up on`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerResult.Interrupted(RuntimeException())))

    assertThat(actions).containsExactly(PirtchLoginInfoScreenActions.SaveToPasswordManager(accountId = ACCOUNT_ID, recoveryKey = aep.displayValue))

    viewModel.onEvent(PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerResult.Interrupted(RuntimeException())))

    assertThat(actions).containsExactly(PirtchLoginInfoScreenActions.SaveToPasswordManager(accountId = ACCOUNT_ID, recoveryKey = aep.displayValue))
    assertThat(viewModel.state.value.dialogs.saveFailed).isEqualTo(true)
  }

  @Test
  fun `a save the password manager refused shows the failed-save dialog`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerError.SavePromptDisabled(RuntimeException())),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.dialogs?.saveFailed).isEqualTo(true)
  }

  @Test
  fun `a save that failed unexpectedly shows the unknown error dialog`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(),
      PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(CredentialManagerError.Unexpected(RuntimeException())),
      {}
    ) { emittedState = it }

    assertThat(emittedState?.dialogs?.unknownError).isEqualTo(true)
  }

  @Test
  fun `ConfirmSavedContinueClicked reads the login back out of the password manager`() = runTest(testDispatcher) {
    val actions = mutableListOf<PirtchLoginInfoScreenActions>()
    backgroundScope.launch { viewModel.actions.toList(actions) }

    viewModel.onEvent(PirtchLoginInfoScreenEvents.ConfirmSavedContinueClicked)

    assertThat(actions).containsExactly(PirtchLoginInfoScreenActions.ReadBackFromPasswordManager(accountId = ACCOUNT_ID))
    assertThat(viewModel.state.value.showConfirmSavedSheet).isEqualTo(false)
  }

  @Test
  fun `a credential that matches the login advances to the add username screen`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()

    viewModel.applyEvent(
      PirtchLoginInfoState(aci = ACI_VALUE, aep = aep, showSpinner = true),
      PirtchLoginInfoScreenEvents.SavedCredentialRetrieved(UsernamePasswordCredential(username = ACCOUNT_ID, password = aep.displayValue)),
      { parentEvents.add(it) }
    ) {}

    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.AddUsername))
  }

  @Test
  fun `a credential that does not match the login shows the not-confirmed dialog`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(aci = ACI_VALUE, aep = aep, showSpinner = true),
      PirtchLoginInfoScreenEvents.SavedCredentialRetrieved(UsernamePasswordCredential(username = ACCOUNT_ID, password = AccountEntropyPool.generate().displayValue)),
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.dialogs?.saveNotConfirmed).isEqualTo(true)
    assertThat(emittedState?.showSpinner).isEqualTo(false)
    assertThat(parentEvents).isEmpty()
  }

  @Test
  fun `no credential at all shows the not-confirmed dialog`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(aci = ACI_VALUE, aep = aep, showSpinner = true),
      PirtchLoginInfoScreenEvents.SavedCredentialRetrieved(null),
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.dialogs?.saveNotConfirmed).isEqualTo(true)
    assertThat(parentEvents).isEmpty()
  }

  @Test
  fun `SeeLoginInfoAgainClicked drops the sheet and shows the login again`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(showConfirmSavedSheet = true),
      PirtchLoginInfoScreenEvents.SeeLoginInfoAgainClicked,
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginViewDetails))
  }

  @Test
  fun `ConfirmSavedSheetDismissed drops the sheet`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(PirtchLoginInfoState(showConfirmSavedSheet = true), PirtchLoginInfoScreenEvents.ConfirmSavedSheetDismissed, {}) { emittedState = it }

    assertThat(emittedState?.showConfirmSavedSheet).isEqualTo(false)
  }

  @Test
  fun `SaveManuallyClicked advances to the save your login screen`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()

    viewModel.applyEvent(PirtchLoginInfoState(), PirtchLoginInfoScreenEvents.SaveManuallyClicked, { parentEvents.add(it) }) {}

    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginViewDetailsForManualSave))
  }

  @Test
  fun `SaveManuallyClicked from the not-confirmed dialog clears it on the way out`() = runTest(testDispatcher) {
    val parentEvents = mutableListOf<RegistrationFlowEvent>()
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(dialogs = PirtchLoginInfoState.Dialogs(saveNotConfirmed = true)),
      PirtchLoginInfoScreenEvents.SaveManuallyClicked,
      { parentEvents.add(it) }
    ) { emittedState = it }

    assertThat(emittedState?.dialogs).isEqualTo(PirtchLoginInfoState.Dialogs())
    assertThat(parentEvents).containsExactly(RegistrationFlowEvent.NavigateToScreen(RegistrationRoute.PirtchLoginViewDetailsForManualSave))
  }

  @Test
  fun `SaveManuallyClicked leaves nothing behind in the view model that outlives the navigation`() = runTest(testDispatcher) {
    viewModel.onEvent(PirtchLoginInfoScreenEvents.SavedCredentialRetrieved(null))

    assertThat(viewModel.state.value.dialogs.saveNotConfirmed).isEqualTo(true)

    viewModel.onEvent(PirtchLoginInfoScreenEvents.SaveManuallyClicked)

    assertThat(viewModel.state.value.dialogs.saveNotConfirmed).isEqualTo(false)
  }

  @Test
  fun `SaveNotConfirmedDialogDismissed clears the not-confirmed dialog`() = runTest(testDispatcher) {
    var emittedState: PirtchLoginInfoState? = null

    viewModel.applyEvent(
      PirtchLoginInfoState(dialogs = PirtchLoginInfoState.Dialogs(saveNotConfirmed = true)),
      PirtchLoginInfoScreenEvents.SaveNotConfirmedDialogDismissed,
      {}
    ) { emittedState = it }

    assertThat(emittedState?.dialogs?.saveNotConfirmed).isEqualTo(false)
  }
}
