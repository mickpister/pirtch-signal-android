package org.thoughtcrime.securesms.testing

import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.pirtch.core.database.deleteAll
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.ServiceId.PNI
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.ThreadTable
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import java.util.UUID

/**
 * Sets up bare-minimum to allow writing unit tests against the database,
 * including setting up the local ACI and PNI pair.
 *
 * @param deleteAllThreadsOnEachRun Run deleteAllThreads between each unit test
 */
class PirtchDatabaseRule(
  private val deleteAllThreadsOnEachRun: Boolean = true
) : TestWatcher() {

  val localAci: ACI = ACI.from(UUID.randomUUID())
  val localPni: PNI = PNI.from(UUID.randomUUID())

  override fun starting(description: Description?) {
    deleteAllThreads()

    PirtchStore.account.setAci(localAci)
    PirtchStore.account.setPni(localPni)
  }

  override fun finished(description: Description?) {
    deleteAllThreads()
  }

  private fun deleteAllThreads() {
    if (deleteAllThreadsOnEachRun) {
      PirtchDatabase.threads.deleteAllConversations()
      PirtchDatabase.rawDatabase.deleteAll(ThreadTable.TABLE_NAME)
    }
  }
}
