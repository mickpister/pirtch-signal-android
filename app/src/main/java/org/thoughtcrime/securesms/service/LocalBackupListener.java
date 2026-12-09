package org.thoughtcrime.securesms.service;


import android.content.Context;

import androidx.annotation.NonNull;

import org.pirtch.core.util.JavaTimeExtensionsKt;
import org.pirtch.core.util.logging.Log;
import org.thoughtcrime.securesms.jobs.LocalBackupJob;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;

import java.time.LocalDateTime;
import java.util.Random;
import java.util.concurrent.TimeUnit;

public class LocalBackupListener extends PersistentAlarmManagerListener {

  private static final String TAG = Log.tag(LocalBackupListener.class);

  private static final int BACKUP_JITTER_WINDOW_SECONDS = Math.toIntExact(TimeUnit.MINUTES.toSeconds(10));

  @Override
  protected boolean shouldScheduleExact() {
    return true;
  }

  @Override
  protected long getNextScheduledExecutionTime(Context context) {
    return PirtchStore.settings().getLocalBackupNextTime();
  }

  @Override
  protected long onAlarm(Context context, long scheduledTime) {
    if (!PirtchStore.account().isRegistered() || PirtchStore.account().isUnauthorizedReceived()) {
      Log.w(TAG, "Skipping scheduled local backup, not registered.");
      return setNextBackupTimeToIntervalFromNow(context);
    }

    if (PirtchStore.settings().isBackupEnabled()) {
      LocalBackupJob.enqueue(false);
    }

    if (PirtchStore.backup().getNewLocalBackupsEnabled()) {
      LocalBackupJob.enqueueArchive(PirtchStore.settings().isBackupEnabled());
    }

    return setNextBackupTimeToIntervalFromNow(context);
  }

  public static void schedule(Context context) {
    if (PirtchStore.settings().isBackupEnabled() || PirtchStore.backup().getNewLocalBackupsEnabled()) {
      new LocalBackupListener().onReceive(context, getScheduleIntent());
    }
  }

  public static long setNextBackupTimeToIntervalFromNow(@NonNull Context context) {
    LocalDateTime now    = LocalDateTime.now();
    int           hour   = PirtchStore.settings().getBackupHour();
    int           minute = PirtchStore.settings().getBackupMinute();
    LocalDateTime next   = MessageBackupListener.getNextDailyBackupTimeFromNowWithJitter(now, hour, minute, BACKUP_JITTER_WINDOW_SECONDS, new Random());

    long nextTime = JavaTimeExtensionsKt.toMillis(next);

    PirtchStore.settings().setLocalBackupNextTime(nextTime);

    return nextTime;
  }
}
