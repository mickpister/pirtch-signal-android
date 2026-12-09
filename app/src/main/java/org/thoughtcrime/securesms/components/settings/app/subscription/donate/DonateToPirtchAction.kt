package org.thoughtcrime.securesms.components.settings.app.subscription.donate

import org.pirtch.donations.InAppPaymentType
import org.thoughtcrime.securesms.database.InAppPaymentTable

sealed class DonateToPirtchAction {
  data class DisplayCurrencySelectionDialog(val inAppPaymentType: InAppPaymentType, val supportedCurrencies: List<String>) : DonateToPirtchAction()
  data class DisplayGatewaySelectorDialog(val inAppPayment: InAppPaymentTable.InAppPayment) : DonateToPirtchAction()
  data object CancelSubscription : DonateToPirtchAction()
  data class UpdateSubscription(val inAppPayment: InAppPaymentTable.InAppPayment, val isLongRunning: Boolean) : DonateToPirtchAction()
}
