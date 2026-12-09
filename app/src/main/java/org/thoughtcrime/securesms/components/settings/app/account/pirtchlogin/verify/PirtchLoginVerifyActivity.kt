/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin.verify

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.pirtch.core.ui.compose.CollectActions
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.pirtch.core.ui.util.ViewUtil
import org.pirtch.core.ui.viewModel
import org.pirtch.core.util.logging.Log
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryScreen
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryScreenActions
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginVerifyActions
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginVerifyViewModel
import org.thoughtcrime.securesms.PassphraseRequiredActivity
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.megaphone.PirtchLoginReminderSchedule
import org.thoughtcrime.securesms.util.CommunicationActions

/**
 * Hosts [PirtchLoginCredentialEntryScreen] for the Pirtch Login reminder megaphone, so the user can prove they still
 * know their login. Finishes with [RESULT_OK] once they do, and with [RESULT_CANCELED] otherwise.
 */
class PirtchLoginVerifyActivity : PassphraseRequiredActivity() {

  companion object {
    private val TAG = Log.tag(PirtchLoginVerifyActivity::class)

    const val REQUEST_CODE = 1207

    @JvmStatic
    fun createIntent(context: Context): Intent {
      return Intent(context, PirtchLoginVerifyActivity::class.java)
    }
  }

  override fun onCreate(savedInstanceState: Bundle?, ready: Boolean) {
    super.onCreate(savedInstanceState, ready)

    val aci = PirtchStore.account.aci
    val aep = PirtchStore.account.accountEntropyPoolOrNull

    if (aci == null || aep == null) {
      Log.w(TAG, "There is no login on this device to verify against. aci: ${aci != null}, aep: ${aep != null}")
      finish()
      return
    }

    val viewModel by viewModel { PirtchLoginVerifyViewModel(expectedAci = aci, expectedAep = aep) }

    setContent {
      val state by viewModel.state.collectAsStateWithLifecycle()

      CollectActions(viewModel.actions) { action -> handleAction(action) }

      PirtchTheme {
        PirtchLoginCredentialEntryScreen(
          state = state,
          onEvent = viewModel::onEvent
        )
      }
    }
  }

  private fun handleAction(action: PirtchLoginVerifyActions) {
    when (action) {
      PirtchLoginVerifyActions.Verified -> {
        PirtchLoginReminderSchedule.onVerified()
        ViewUtil.hideKeyboard(this, window.decorView)
        setResult(RESULT_OK)
        finish()
      }
      PirtchLoginVerifyActions.Close -> {
        ViewUtil.hideKeyboard(this, window.decorView)
        finish()
      }
      PirtchLoginVerifyActions.OpenNeedHelpArticle -> {
        CommunicationActions.openBrowserLink(this, PirtchLoginCredentialEntryScreenActions.NEED_HELP_ARTICLE_URL)
      }
    }
  }
}
