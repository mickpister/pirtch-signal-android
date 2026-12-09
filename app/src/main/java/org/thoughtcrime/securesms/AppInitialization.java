package org.thoughtcrime.securesms;

import android.content.Context;

import androidx.annotation.NonNull;

import org.pirtch.core.util.Util;
import org.pirtch.core.util.logging.Log;
import org.pirtch.storage.keyvalue.PlainTextKeyValueStore;
import org.thoughtcrime.securesms.database.PirtchDatabase;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.jobmanager.JobManager;
import org.thoughtcrime.securesms.jobs.DeleteAbandonedAttachmentsJob;
import org.thoughtcrime.securesms.jobs.EmojiSearchIndexDownloadJob;
import org.thoughtcrime.securesms.jobs.QuoteThumbnailBackfillJob;
import org.thoughtcrime.securesms.jobs.StickerPackDownloadJob;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.migrations.ApplicationMigrations;
import org.thoughtcrime.securesms.migrations.QuoteThumbnailBackfillMigrationJob;
import org.thoughtcrime.securesms.notifications.NotificationChannels;
import org.thoughtcrime.securesms.recipients.RecipientIds;
import org.thoughtcrime.securesms.stickers.BlessedPacks;

/**
 * Rule of thumb: if there's something you want to do on the first app launch that involves
 * persisting state to the database, you'll almost certainly *also* want to do it post backup
 * restore, since a backup restore will wipe the current state of the database.
 */
public final class AppInitialization {

  private static final String TAG = Log.tag(AppInitialization.class);

  private AppInitialization() {}

  public static void onFirstEverAppLaunch(@NonNull Context context) {
    Log.i(TAG, "onFirstEverAppLaunch()");

    PlainTextKeyValueStore.setAppMigrationVersion(ApplicationMigrations.CURRENT_VERSION);
    PirtchStore.misc().setJobManagerVersion(JobManager.CURRENT_VERSION);
    PlainTextKeyValueStore.setLastVersionCode(BuildConfig.VERSION_CODE);
    PirtchStore.tooltips().markStickerIntroTooltipSeen();
    PirtchStore.settings().setPassphraseDisabled(true);
    PirtchStore.settings().setReadReceiptsEnabled(true);
    PirtchStore.settings().setTypingIndicatorsEnabled(true);
    AppDependencies.getMegaphoneRepository().onFirstEverAppLaunch();
    PirtchStore.onFirstEverAppLaunch();
    AppDependencies.getJobManager().addAll(BlessedPacks.getFirstInstallJobs());
  }

  public static void onPostBackupRestore(@NonNull Context context) {
    Log.i(TAG, "onPostBackupRestore()");

    AppDependencies.getMegaphoneRepository().onFirstEverAppLaunch();
    PirtchStore.onPostBackupRestore();
    PirtchStore.onFirstEverAppLaunch();
    PirtchStore.onboarding().clearAll();
    PirtchStore.settings().setPassphraseDisabled(true);
    PirtchStore.notificationProfile().setHasSeenTooltip(true);
    if (NotificationChannels.supported()) {
      NotificationChannels.getInstance().updateMessageVibrate(PirtchStore.settings().isMessageVibrateEnabled());
    }
    PirtchStore.settings().setPassphraseDisabled(true);
    AppDependencies.getJobManager().addAll(BlessedPacks.getFirstInstallJobs());
    EmojiSearchIndexDownloadJob.scheduleImmediately();
    DeleteAbandonedAttachmentsJob.enqueue();

    RecipientIds.clearCache();
    PirtchDatabase.remappedRecords().clearCache();
    PirtchDatabase.threads().clearCache();
    AppDependencies.getRecipientCache().clear();
    AppDependencies.getRecipientCache().clearSelf();

    if (PirtchStore.misc().startedQuoteThumbnailMigration()) {
      AppDependencies.getJobManager().add(new QuoteThumbnailBackfillJob());
    } else {
      AppDependencies.getJobManager().add(new QuoteThumbnailBackfillMigrationJob());
    }
  }

  /**
   * Temporary migration method that does the safest bits of {@link #onFirstEverAppLaunch(Context)}
   */
  public static void onRepairFirstEverAppLaunch(@NonNull Context context) {
    Log.w(TAG, "onRepairFirstEverAppLaunch()");

    PlainTextKeyValueStore.setAppMigrationVersion(ApplicationMigrations.CURRENT_VERSION);
    PirtchStore.misc().setJobManagerVersion(JobManager.CURRENT_VERSION);
    PlainTextKeyValueStore.setLastVersionCode(BuildConfig.VERSION_CODE);
    PirtchStore.tooltips().markStickerIntroTooltipSeen();
    PirtchStore.settings().setPassphraseDisabled(true);
    AppDependencies.getMegaphoneRepository().onFirstEverAppLaunch();
    PirtchStore.onFirstEverAppLaunch();
    AppDependencies.getJobManager().addAll(BlessedPacks.getFirstInstallJobs());
  }
}
