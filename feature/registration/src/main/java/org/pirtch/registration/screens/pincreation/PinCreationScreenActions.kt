/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pincreation

sealed interface PinCreationScreenActions {
  /** Open the article explaining Pirtch PINs. */
  data object OpenLearnMoreArticle : PinCreationScreenActions
}
