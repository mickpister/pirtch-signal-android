/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.storage.database

import net.zetetic.database.sqlcipher.SQLiteDatabase

/**
 * Simple interface for common methods across our various [net.zetetic.database.sqlcipher.SQLiteOpenHelper]s.
 */
interface PirtchDatabaseOpenHelper {
  val sqlCipherDatabase: SQLiteDatabase
}
