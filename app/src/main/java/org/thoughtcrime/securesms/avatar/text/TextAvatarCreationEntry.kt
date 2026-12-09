/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.avatar.text

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.pirtch.appsettings.routes.AppSettingsNavigationEvent
import org.pirtch.core.ui.compose.CollectActions
import org.pirtch.core.ui.navigation.LocalResultEventBus
import org.pirtch.emoji.LocalEmojiTextInput
import org.thoughtcrime.securesms.avatar.Avatar
import org.thoughtcrime.securesms.avatar.picker.AvatarEditorResult
import org.thoughtcrime.securesms.components.emoji.PirtchEmojiTextInput

/**
 * Hosts [TextAvatarCreationScreen], starting from [initialAvatar] and sending the finished avatar to the host's result
 * bus as an [AvatarEditorResult].
 */
@Composable
fun TextAvatarCreationEntry(initialAvatar: Avatar.Text, parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  val viewModel: TextAvatarCreationViewModel = viewModel { TextAvatarCreationViewModel(initialAvatar) }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val resultBus = LocalResultEventBus.current

  CollectActions(viewModel.actions) { action ->
    when (action) {
      is TextAvatarCreationAction.Finish -> {
        resultBus.sendResult(result = AvatarEditorResult(action.avatar))
        parentEventEmitter(AppSettingsNavigationEvent.NavigateBack())
      }

      TextAvatarCreationAction.Close -> parentEventEmitter(AppSettingsNavigationEvent.NavigateBack())
    }
  }

  CompositionLocalProvider(LocalEmojiTextInput provides PirtchEmojiTextInput) {
    TextAvatarCreationScreen(
      state = state,
      onEvent = viewModel::onEvent
    )
  }
}
