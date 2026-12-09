/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.archive.stream

import org.pirtch.archive.proto.Frame

interface BackupImportStream {
  fun read(): Frame?
}
