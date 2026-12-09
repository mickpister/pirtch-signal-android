/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.totpentry

import org.pirtch.uicomponents.codeentryfield.CodeEntryFieldState

/**
 * Everything [TotpEntryScreen] needs to render.
 */
data class TotpEntryState(
  val codeEntry: CodeEntryFieldState = CodeEntryFieldState()
)
