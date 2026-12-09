/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.keyvalue

import org.pirtch.storage.keyvalue.RegistrationValues
import org.pirtch.storage.keyvalue.Skipped
import org.pirtch.storage.keyvalue.isTerminal
import org.pirtch.storage.protos.RestoreDecisionState
import org.thoughtcrime.securesms.dependencies.AppDependencies

/**
 * App-layer reactions to changes in [PirtchStore] values.
 */
object PirtchStoreChangeListeners {

  fun register(store: PirtchStore) {
    val registration = store.registrationValues

    registration.addChangeListener(RegistrationValues.RESTORE_DECISION_STATE, defaultValue = RestoreDecisionState.Skipped, RestoreDecisionState.ADAPTER) { state ->
      if (state.isTerminal) {
        AppDependencies.incomingMessageObserver.notifyRestoreDecisionMade()
      }
    }
  }
}
