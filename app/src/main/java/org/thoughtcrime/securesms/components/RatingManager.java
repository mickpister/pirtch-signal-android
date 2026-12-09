package org.thoughtcrime.securesms.components;

import android.content.Context;
import android.content.DialogInterface;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.pirtch.core.util.PlayStoreUtil;
import org.pirtch.core.util.logging.Log;
import org.thoughtcrime.securesms.BuildConfig;
import org.thoughtcrime.securesms.R;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.util.VersionTracker;

import java.util.concurrent.TimeUnit;

public class RatingManager {

  private static final int DAYS_SINCE_INSTALL_THRESHOLD  = 7;
  private static final int DAYS_UNTIL_REPROMPT_THRESHOLD = 4;

  private static final String TAG = Log.tag(RatingManager.class);

  public static void showRatingDialogIfNecessary(Context context) {
    if (!PirtchStore.misc().getRatingEnabled() || BuildConfig.MANAGES_APP_UPDATES) return;

    long daysSinceInstall = VersionTracker.getDaysSinceFirstInstalled(context);
    long laterTimestamp   = PirtchStore.misc().getRatingLaterTimestamp();

    if (daysSinceInstall >= DAYS_SINCE_INSTALL_THRESHOLD &&
        System.currentTimeMillis() >= laterTimestamp)
    {
      showRatingDialog(context);
    }
  }

  private static void showRatingDialog(final Context context) {
    new MaterialAlertDialogBuilder(context)
       .setTitle(R.string.RatingManager_rate_this_app)
       .setMessage(R.string.RatingManager_if_you_enjoy_using_this_app_please_take_a_moment)
       .setPositiveButton(R.string.RatingManager_rate_now, new DialogInterface.OnClickListener() {
         @Override
         public void onClick(DialogInterface dialog, int which) {
           PirtchStore.misc().setRatingEnabled(false);
           PlayStoreUtil.openPlayStoreOrOurApkDownloadPage(context);
         }
       })
       .setNegativeButton(R.string.RatingManager_no_thanks, new DialogInterface.OnClickListener() {
         @Override
         public void onClick(DialogInterface dialog, int which) {
           PirtchStore.misc().setRatingEnabled(false);
         }
       })
       .setNeutralButton(R.string.RatingManager_later, new DialogInterface.OnClickListener() {
         @Override
         public void onClick(DialogInterface dialog, int which) {
           long waitUntil = System.currentTimeMillis() + TimeUnit.DAYS.toMillis(DAYS_UNTIL_REPROMPT_THRESHOLD);
           PirtchStore.misc().setRatingLaterTimestamp(waitUntil);
         }
       })
       .show();
  }
}
