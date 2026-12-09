/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.keyvalue

import org.pirtch.storage.keyvalue.StorageServiceValues
import org.whispersystems.pirtchservice.api.storage.PirtchStorageManifest

var StorageServiceValues.manifest: PirtchStorageManifest
  get() = manifestBytes?.let { PirtchStorageManifest.deserialize(it) } ?: PirtchStorageManifest.EMPTY
  set(value) {
    manifestBytes = value.serialize()
  }
