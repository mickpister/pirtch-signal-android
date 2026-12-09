/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.profiles.manage.about

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.pirtch.appsettings.about.EditAboutScreen
import org.pirtch.appsettings.routes.AppSettingsNavigationEvent
import org.pirtch.emoji.LocalEmojiTextInput
import org.thoughtcrime.securesms.components.emoji.PirtchEmojiTextInput
import org.thoughtcrime.securesms.mediakeyboard.PirtchEmojiPicker

/**
 * Hosts [EditAboutScreen]. The view model navigates by sending events to [parentEventEmitter], so this works from
 * whichever host owns the back stack.
 */
@Composable
fun EditAboutEntry(parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  val viewModel: EditAboutViewModel = viewModel { EditAboutViewModel(parentEventEmitter, createSavedStateHandle()) }
  val state by viewModel.state.collectAsStateWithLifecycle()

  CompositionLocalProvider(LocalEmojiTextInput provides PirtchEmojiTextInput) {
    EditAboutScreen(
      state = state,
      onEvent = viewModel::onEvent,
      emojiPicker = { onEmojiSelected -> PirtchEmojiPicker(onEmojiSelected) }
    )
  }
}
