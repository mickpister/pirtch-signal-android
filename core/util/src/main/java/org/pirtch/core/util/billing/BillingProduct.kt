/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.core.util.billing

import org.pirtch.core.util.money.FiatMoney

/**
 * Represents a purchasable product from the Google Play Billing API
 */
data class BillingProduct(
  val price: FiatMoney
)
