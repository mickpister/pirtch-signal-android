/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.testutil

import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.rules.ExternalResource
import org.pirtch.core.util.PartAuthorityUris
import org.thoughtcrime.securesms.BuildConfig
import org.thoughtcrime.securesms.database.DatabaseTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RemappedRecordsTestHelper
import org.thoughtcrime.securesms.database.SQLiteDatabase
import org.thoughtcrime.securesms.database.SearchTable
import org.thoughtcrime.securesms.recipients.RecipientIds
import org.thoughtcrime.securesms.testing.JdbcSqliteDatabase
import org.thoughtcrime.securesms.testing.TestPirtchDatabase
import net.zetetic.database.sqlcipher.SQLiteDatabase as SQLCipherSQLiteDatabase

class PirtchDatabaseRule : ExternalResource() {

  lateinit var pirtchDatabase: TestPirtchDatabase

  val readableDatabase: SQLiteDatabase
    get() = pirtchDatabase.pirtchReadableDatabase

  val writeableDatabase: SQLiteDatabase
    get() = pirtchDatabase.pirtchWritableDatabase

  override fun before() {
    PartAuthorityUris.init(BuildConfig.APPLICATION_ID)

    RecipientIds.clearCache()
    RemappedRecordsTestHelper.resetInstance()
    DatabaseTable.clearTableReferencesForTests()

    pirtchDatabase = inMemoryPirtchDatabase()

    mockkObject(PirtchDatabase)
    every { PirtchDatabase.instance } returns pirtchDatabase
    every { PirtchDatabase.inTransaction } answers { pirtchDatabase.pirtchWritableDatabase.inTransaction() }
    every { PirtchDatabase.rawDatabase } returns rawDatabaseDelegatingTransactionsToTestDatabase()
  }

  /**
   * The test database is backed by sqlite-jdbc rather than SQLCipher, so there's no real
   * [SQLCipherSQLiteDatabase] to hand out. Callers that grab [PirtchDatabase.rawDatabase] do so to control
   * transactions, so that's what we wire up here. Everything else is relaxed and does nothing.
   */
  private fun rawDatabaseDelegatingTransactionsToTestDatabase(): SQLCipherSQLiteDatabase {
    return mockk(relaxed = true) {
      every { beginTransaction() } answers { writeableDatabase.beginTransaction() }
      every { beginTransactionNonExclusive() } answers { writeableDatabase.beginTransactionNonExclusive() }
      every { setTransactionSuccessful() } answers { writeableDatabase.setTransactionSuccessful() }
      every { endTransaction() } answers { writeableDatabase.endTransaction() }
      every { inTransaction() } answers { writeableDatabase.inTransaction() }
    }
  }

  override fun after() {
    unmockkObject(PirtchDatabase)
    pirtchDatabase.close()
    RecipientIds.clearCache()
    RemappedRecordsTestHelper.resetInstance()
    DatabaseTable.clearTableReferencesForTests()
  }

  companion object {
    /**
     * Create an in-memory only database mimicking one created fresh for Pirtch. Uses sqlite-jdbc
     * (org.xerial) to provide a modern SQLite with FTS5 and JSON1 support, bypassing Robolectric's
     * limited native SQLite.
     */
    private fun inMemoryPirtchDatabase(): TestPirtchDatabase {
      val db = JdbcSqliteDatabase.createInMemory()
      val pirtchDatabase = TestPirtchDatabase(ApplicationProvider.getApplicationContext(), db, db)
      pirtchDatabase.onCreateTablesIndexesAndTriggers(pirtchDatabase.pirtchWritableDatabase)
      SearchTable.CREATE_TABLE.forEach { pirtchDatabase.pirtchWritableDatabase.execSQL(it) }
      SearchTable.CREATE_TRIGGERS.forEach { pirtchDatabase.pirtchWritableDatabase.execSQL(it) }

      return pirtchDatabase
    }
  }
}
