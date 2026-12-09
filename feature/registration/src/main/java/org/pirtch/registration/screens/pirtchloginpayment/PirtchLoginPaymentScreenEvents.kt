/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.pirtchloginpayment

import org.pirtch.core.util.billing.OneTimePurchaseResult

sealed class PirtchLoginPaymentScreenEvents {
  /** Emitted once when the screen is created to load initial data (namely the purchase price) into the state. */
  data object Initialize : PirtchLoginPaymentScreenEvents()

  /** The check for a paid-for but unredeemed Pirtch Login purchase finished. */
  data class UnredeemedPurchaseLoaded(val hasUnredeemedPurchase: Boolean) : PirtchLoginPaymentScreenEvents()

  /** Google Play became able to take a payment, and the price lookup that follows has started. */
  data class PaymentInfoLoading(val paymentAvailability: PaymentAvailability) : PirtchLoginPaymentScreenEvents()

  /** A lookup of whether Google Play can take a payment, and the resulting price, finished. */
  data class PaymentInfoLoaded(val paymentAvailability: PaymentAvailability, val price: PirtchLoginPaymentState.Price) : PirtchLoginPaymentScreenEvents()

  /** The screen came back to the foreground, which is the cue to re-check anything the user went off to fix. */
  data object Foregrounded : PirtchLoginPaymentScreenEvents()

  /** The user tapped the back arrow. */
  data object BackClicked : PirtchLoginPaymentScreenEvents()

  /** The user tapped the "learn more" link in the description. */
  data object LearnMoreClicked : PirtchLoginPaymentScreenEvents()

  /** The user tapped "learn more" on the dialog explaining that Google Play cannot take a payment. */
  data object PaymentUnavailableLearnMoreClicked : PirtchLoginPaymentScreenEvents()

  /** The user selected one of the two options. */
  data class OptionSelected(val option: PirtchLoginPaymentState.Option) : PirtchLoginPaymentScreenEvents()

  /** The user tapped retry on the purchase card after the price lookup failed. */
  data object PriceRetryClicked : PirtchLoginPaymentScreenEvents()

  /** The user edited the manually-pasted receipt credential that skips the purchase flow. */
  data class ManualReceiptCredentialChanged(val value: ManualReceiptCredential) : PirtchLoginPaymentScreenEvents()

  /** The user tapped the primary action button, committing to the currently selected option. */
  data object ContinueClicked : PirtchLoginPaymentScreenEvents()

  /**
   * The Google Play purchase sheet the UI layer launched has resolved. Carries only the outcome -- the activity that
   * hosted the sheet stays in the UI layer.
   */
  data class PurchaseFlowCompleted(val result: OneTimePurchaseResult) : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the network error dialog. */
  data object NetworkErrorDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the unknown error dialog. */
  data object UnknownErrorDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the failed-purchase dialog. */
  data object PurchaseFailedDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the dialog saying Pirtch Login can't be bought here. */
  data object PurchaseUnavailableDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the dialog saying their payment hasn't settled yet. */
  data object PurchasePendingDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the invalid-receipt-credential dialog. */
  data object InvalidReceiptCredentialDialogDismissed : PirtchLoginPaymentScreenEvents()

  /** The user asked to install or update Google Play services from the dialog explaining that it is not usable. */
  data object MakeGooglePlayServicesAvailableClicked : PirtchLoginPaymentScreenEvents()

  /** The user asked to open the Play Store so they can sign into it. */
  data object OpenPlayStoreClicked : PirtchLoginPaymentScreenEvents()

  /** The user dismissed the dialog explaining that Google Play cannot take a payment. */
  data object PaymentUnavailableDialogDismissed : PirtchLoginPaymentScreenEvents()
}
