/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchlogincredentials

/** What [PirtchLoginVerifyViewModel] asks its host to do, since the check runs outside the registration flow. */
sealed interface PirtchLoginVerifyActions {
  /** The user typed in the login that matches their account. */
  data object Verified : PirtchLoginVerifyActions

  /** The user backed out without verifying. */
  data object Close : PirtchLoginVerifyActions

  /** Open the article explaining where to find your Pirtch Login. */
  data object OpenNeedHelpArticle : PirtchLoginVerifyActions
}
