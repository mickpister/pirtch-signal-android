/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.core.models.storageservice

interface StorageCipherKey {
  fun serialize(): ByteArray
}
