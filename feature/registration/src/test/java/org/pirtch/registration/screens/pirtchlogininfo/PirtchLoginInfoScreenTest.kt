/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogininfo

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import assertk.assertThat
import assertk.assertions.contains
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.ui.CoreUiDependenciesRule
import org.pirtch.core.ui.compose.Dialogs
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.pirtch.registration.R
import org.pirtch.registration.test.TestTags
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PirtchLoginInfoScreenTest {

  companion object {
    private val ACI_VALUE = ACI.from(UUID.fromString("a6b28482-2e32-83d0-7f23-91360a4c2b91"))
    private val AEP = AccountEntropyPool("uy38jh2778hjjhj8lk19ga61s672jsj089r023s6a57809bap92j2yh5t326vv7t")
  }

  @get:Rule
  val composeTestRule = createComposeRule()

  @get:Rule
  val coreUiDependenciesRule = CoreUiDependenciesRule(ApplicationProvider.getApplicationContext())

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val events = mutableListOf<PirtchLoginInfoScreenEvents>()

  @Test
  fun `when save to password manager is clicked, SaveToPasswordManagerClicked is emitted`() {
    setContent()

    composeTestRule.onNodeWithTag(TestTags.PIRTCH_LOGIN_INFO_SAVE_TO_PASSWORD_MANAGER_BUTTON).performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.SaveToPasswordManagerClicked)
  }

  @Test
  fun `when there is no password manager, the save to password manager button is still shown and clickable`() {
    setContent(isPasswordManagerAvailable = false)

    composeTestRule.onNodeWithTag(TestTags.PIRTCH_LOGIN_INFO_SAVE_TO_PASSWORD_MANAGER_BUTTON).assertIsDisplayed().performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.SaveToPasswordManagerClicked)
  }

  @Test
  fun `when save manually is clicked, SaveManuallyClicked is emitted`() {
    setContent()

    composeTestRule.onNodeWithTag(TestTags.PIRTCH_LOGIN_INFO_SAVE_MANUALLY_BUTTON).performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.SaveManuallyClicked)
  }

  @Test
  fun `when confirm on the confirm sheet is clicked, ConfirmSavedContinueClicked is emitted`() {
    setContent(showConfirmSavedSheet = true)

    composeTestRule.onNodeWithTag(TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_CONFIRM_BUTTON).performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.ConfirmSavedContinueClicked)
  }

  @Test
  fun `when see login info again on the confirm sheet is clicked, SeeLoginInfoAgainClicked is emitted`() {
    setContent(showConfirmSavedSheet = true)

    composeTestRule.onNodeWithTag(TestTags.CONFIRM_LOGIN_SAVED_TO_PASSWORD_MANAGER_SEE_LOGIN_INFO_AGAIN_BUTTON).performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.SeeLoginInfoAgainClicked)
  }

  @Test
  fun `the not-confirmed dialog is up for as long as the state says the save could not be confirmed`() {
    var dialogs by mutableStateOf(PirtchLoginInfoState.Dialogs(saveNotConfirmed = true))
    composeTestRule.setContent {
      PirtchTheme {
        PirtchLoginInfoScreen(
          state = PirtchLoginInfoState(aci = ACI_VALUE, aep = AEP, isPasswordManagerAvailable = true, dialogs = dialogs),
          onEvent = { events += it }
        )
      }
    }

    composeTestRule.onNodeWithText(context.getString(R.string.PirtchLoginInfoScreen__error_confirming_login_info)).assertIsDisplayed()

    dialogs = PirtchLoginInfoState.Dialogs()

    composeTestRule.onNodeWithText(context.getString(R.string.PirtchLoginInfoScreen__error_confirming_login_info)).assertDoesNotExist()
  }

  @Test
  fun `when save manually on the not-confirmed dialog is clicked, SaveManuallyClicked is emitted`() {
    setContent(dialogs = PirtchLoginInfoState.Dialogs(saveNotConfirmed = true))

    composeTestRule.onNodeWithTag(Dialogs.TEST_TAG_ADVANCED_ALERT_DIALOG_NEUTRAL_BUTTON).performClick()

    assertThat(events).contains(PirtchLoginInfoScreenEvents.SaveManuallyClicked)
  }

  private fun setContent(
    showConfirmSavedSheet: Boolean = false,
    isPasswordManagerAvailable: Boolean = true,
    dialogs: PirtchLoginInfoState.Dialogs = PirtchLoginInfoState.Dialogs()
  ) {
    composeTestRule.setContent {
      PirtchTheme {
        PirtchLoginInfoScreen(
          state = PirtchLoginInfoState(
            aci = ACI_VALUE,
            aep = AEP,
            isPasswordManagerAvailable = isPasswordManagerAvailable,
            showConfirmSavedSheet = showConfirmSavedSheet,
            dialogs = dialogs
          ),
          onEvent = { events += it }
        )
      }
    }
  }
}
