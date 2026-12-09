/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.registration.screens.restoreselection

/**
 * Restore options that may be presented on the archive restore selection screen.
 * The available options are determined by the [org.pirtch.registration.StorageController].
 */
enum class ArchiveRestoreOption {
  PirtchSecureBackup,
  LocalBackup,
  DeviceTransfer,
  None
}
