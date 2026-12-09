package org.thoughtcrime.securesms.service

import android.content.Context
import org.pirtch.core.util.toMillis
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.AnalyzeDatabaseJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import java.security.SecureRandom
import java.time.LocalDateTime

/**
 * Schedules database analysis to happen everyday at 3am.
 */
class AnalyzeDatabaseAlarmListener : PersistentAlarmManagerListener() {
  companion object {
    @JvmStatic
    fun schedule(context: Context?) {
      AnalyzeDatabaseAlarmListener().onReceive(context, getScheduleIntent())
    }
  }

  override fun shouldScheduleExact(): Boolean {
    return true
  }

  override fun getNextScheduledExecutionTime(context: Context): Long {
    var nextTime = PirtchStore.misc.nextDatabaseAnalysisTime

    if (nextTime == 0L) {
      nextTime = getNextTime()
      PirtchStore.misc.nextDatabaseAnalysisTime = nextTime
    }

    return nextTime
  }

  override fun onAlarm(context: Context, scheduledTime: Long): Long {
    AppDependencies.jobManager.add(AnalyzeDatabaseJob())

    val nextTime = getNextTime()
    PirtchStore.misc.nextDatabaseAnalysisTime = nextTime

    return nextTime
  }

  private fun getNextTime(): Long {
    val random = SecureRandom()
    return LocalDateTime
      .now()
      .plusDays(1)
      .withHour(2 + random.nextInt(3))
      .withMinute(random.nextInt(60))
      .withSecond(random.nextInt(60))
      .toMillis()
  }
}
