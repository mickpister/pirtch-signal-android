/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.devicetransfer.complete

sealed class DeviceTransferCompleteScreenEvents {
  data object ContinueClicked : DeviceTransferCompleteScreenEvents()
}
