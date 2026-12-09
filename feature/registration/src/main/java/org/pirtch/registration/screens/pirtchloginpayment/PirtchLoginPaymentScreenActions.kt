/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginpayment

import org.pirtch.core.util.billing.PurchaseLauncher

sealed interface PirtchLoginPaymentScreenActions {
  /** Open the article explaining Pirtch Login. */
  data object OpenLearnMoreArticle : PirtchLoginPaymentScreenActions

  /** Open the article explaining why Google Play is required to buy a Pirtch Login. */
  data object OpenPaymentUnavailableArticle : PirtchLoginPaymentScreenActions

  /**
   * Launch the Google Play purchase sheet. The UI layer owns the activity, launches [launcher], and reports the
   * outcome back as [PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted].
   */
  data class LaunchPurchaseFlow(val launcher: PurchaseLauncher) : PirtchLoginPaymentScreenActions

  /** Ask Google Play services to make itself available, installing or updating itself as needed. */
  data object MakeGooglePlayServicesAvailable : PirtchLoginPaymentScreenActions

  /** Open the Play Store, so the user can sign into it. */
  data object OpenPlayStore : PirtchLoginPaymentScreenActions
}
