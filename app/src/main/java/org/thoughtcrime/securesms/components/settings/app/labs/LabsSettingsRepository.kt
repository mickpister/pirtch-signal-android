/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.labs

import org.pirtch.appsettings.labs.LabsSettingsState
import org.thoughtcrime.securesms.keyvalue.PirtchStore

/**
 * Reads and writes the labs feature flags behind [LabsSettingsViewModel].
 */
object LabsSettingsRepository {

  fun getState(): LabsSettingsState {
    return LabsSettingsState(
      individualChatPlaintextExport = PirtchStore.labs.individualChatPlaintextExport,
      storyArchive = PirtchStore.labs.storyArchive,
      incognito = PirtchStore.labs.incognito,
      betterSearch = PirtchStore.labs.betterSearch,
      starredMessages = PirtchStore.labs.starredMessages,
      improvedMessageDeletion = PirtchStore.labs.improvedMessageDeletion
    )
  }

  fun setIndividualChatPlaintextExport(enabled: Boolean) {
    PirtchStore.labs.individualChatPlaintextExport = enabled
  }

  fun setStoryArchive(enabled: Boolean) {
    PirtchStore.labs.storyArchive = enabled
  }

  fun setIncognito(enabled: Boolean) {
    PirtchStore.labs.incognito = enabled
  }

  fun setBetterSearch(enabled: Boolean) {
    PirtchStore.labs.betterSearch = enabled
  }

  fun setStarredMessages(enabled: Boolean) {
    PirtchStore.labs.starredMessages = enabled
  }

  fun setImprovedMessageDeletion(enabled: Boolean) {
    PirtchStore.labs.improvedMessageDeletion = enabled
  }
}
