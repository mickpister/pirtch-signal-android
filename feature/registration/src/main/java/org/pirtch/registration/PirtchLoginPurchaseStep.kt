/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration

import org.pirtch.core.util.billing.PurchaseLauncher

/**
 * Where [RegistrationRepository.startOrCompletePirtchLoginPurchase] left off.
 *
 * The purchase sheet needs an activity, which only the UI layer has, so the repository stops at the point of launch and
 * hands the launcher back rather than taking an activity of its own.
 */
sealed interface PirtchLoginPurchaseStep {

  /**
   * The UI layer must launch [launcher], then pass the outcome to
   * [RegistrationRepository.completePirtchLoginPurchase].
   */
  data class LaunchRequired(val launcher: PurchaseLauncher) : PirtchLoginPurchaseStep

  /** Nothing to launch. Either the purchase was already paid for and has now been redeemed, or it failed outright. */
  data class Finished(val result: PirtchLoginPurchaseResult) : PirtchLoginPurchaseStep
}
