/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediasend

import androidx.annotation.StringRes
import org.pirtch.core.ui.compose.Snackbars

internal data class SnackbarEvent(
  @get:StringRes val message: Int,
  val duration: Snackbars.Duration = Snackbars.Duration.SHORT
)
