/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.privacy.screenlock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.pirtch.appsettings.routes.AppSettingsNavigationEvent
import org.pirtch.appsettings.routes.navigateBack
import org.pirtch.appsettings.screenlock.ScreenLockSettingsAction
import org.pirtch.appsettings.screenlock.ScreenLockSettingsEvent
import org.pirtch.appsettings.screenlock.ScreenLockSettingsScreen
import org.pirtch.core.ui.compose.CollectActions

/**
 * Hosts [ScreenLockSettingsScreen], navigating back through [parentEventEmitter].
 */
@Composable
fun ScreenLockSettingsEntry(parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  val viewModel: ScreenLockSettingsViewModel = viewModel { ScreenLockSettingsViewModel() }
  val state by viewModel.state.collectAsStateWithLifecycle()

  LifecycleResumeEffect(Unit) {
    viewModel.onEvent(ScreenLockSettingsEvent.ScreenResumed)
    onPauseOrDispose { }
  }

  CollectActions(viewModel.actions) { action ->
    when (action) {
      ScreenLockSettingsAction.NavigateBack -> parentEventEmitter.navigateBack()
    }
  }

  ScreenLockSettingsScreen(
    state = state,
    onEvent = viewModel::onEvent
  )
}
