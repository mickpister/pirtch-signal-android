/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.internal.push

data class DeviceLimit(
  val current: Int = 0,
  val max: Int = 0
)
