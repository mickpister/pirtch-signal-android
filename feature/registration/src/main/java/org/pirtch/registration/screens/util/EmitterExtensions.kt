/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.util

import org.pirtch.registration.RegistrationFlowEvent
import org.pirtch.registration.RegistrationRoute

/**
 * Convenience function to emit a navigation event to a parentEmitter.
 */
fun ((RegistrationFlowEvent) -> Unit).navigateTo(route: RegistrationRoute, popCurrent: Boolean = false) {
  this(RegistrationFlowEvent.NavigateToScreen(route, popCurrent))
}

/**
 * Convenience function to emit a navigate-back event to a parentEmitter.
 */
fun ((RegistrationFlowEvent) -> Unit).navigateBack() {
  this(RegistrationFlowEvent.NavigateBack)
}
