package org.thoughtcrime.securesms.testing

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import org.pirtch.core.util.crypto.AttachmentSecret
import org.pirtch.storage.database.DatabaseSecret
import org.thoughtcrime.securesms.database.PirtchDatabase
import java.security.SecureRandom
import net.zetetic.database.sqlcipher.SQLiteDatabase as SQLCipherSQLiteDatabase

/**
 * Test flavor of [PirtchDatabase].
 */
class TestPirtchDatabase(
  context: Application,
  val supportReadableDatabase: SupportSQLiteDatabase,
  val supportWritableDatabase: SupportSQLiteDatabase,
  name: String = PirtchDatabase.DATABASE_NAME
) : PirtchDatabase(context, DatabaseSecret.fromBytes(ByteArray(32).apply { SecureRandom().nextBytes(this) }), AttachmentSecret(null, null, ByteArray(32).apply { SecureRandom().nextBytes(this) }), name) {

  constructor(context: Application, testOpenHelper: SupportSQLiteOpenHelper) : this(context, testOpenHelper.readableDatabase, testOpenHelper.writableDatabase)

  override fun close() {
    supportReadableDatabase.close()
    supportWritableDatabase.close()
  }

  override val databaseName: String
    get() = throw UnsupportedOperationException()

  override fun setWriteAheadLoggingEnabled(enabled: Boolean) {
    throw UnsupportedOperationException()
  }

  override fun onConfigure(db: SQLCipherSQLiteDatabase) {
    throw UnsupportedOperationException()
  }

  override fun onBeforeDelete(db: SQLCipherSQLiteDatabase?) {
    throw UnsupportedOperationException()
  }

  override fun onDowngrade(db: SQLCipherSQLiteDatabase?, oldVersion: Int, newVersion: Int) {
    throw UnsupportedOperationException()
  }

  override fun onOpen(db: net.zetetic.database.sqlcipher.SQLiteDatabase) {
    throw UnsupportedOperationException()
  }

  override fun onCreate(db: net.zetetic.database.sqlcipher.SQLiteDatabase) {
    throw UnsupportedOperationException()
  }

  override fun onUpgrade(db: net.zetetic.database.sqlcipher.SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    throw UnsupportedOperationException()
  }

  override val readableDatabase: SQLCipherSQLiteDatabase
    get() = throw UnsupportedOperationException()

  override val writableDatabase: SQLCipherSQLiteDatabase
    get() = throw UnsupportedOperationException()

  override val rawReadableDatabase: net.zetetic.database.sqlcipher.SQLiteDatabase
    get() = throw UnsupportedOperationException()

  override val rawWritableDatabase: net.zetetic.database.sqlcipher.SQLiteDatabase
    get() = throw UnsupportedOperationException()

  override val pirtchReadableDatabase: org.thoughtcrime.securesms.database.SQLiteDatabase by lazy {
    TestPirtchSQLiteDatabase(supportReadableDatabase)
  }

  override val pirtchWritableDatabase: org.thoughtcrime.securesms.database.SQLiteDatabase by lazy {
    TestPirtchSQLiteDatabase(supportWritableDatabase)
  }

  override val sqlCipherDatabase: SQLCipherSQLiteDatabase
    get() = throw UnsupportedOperationException()

  override fun markCurrent(db: net.zetetic.database.sqlcipher.SQLiteDatabase) {
    throw UnsupportedOperationException()
  }
}
