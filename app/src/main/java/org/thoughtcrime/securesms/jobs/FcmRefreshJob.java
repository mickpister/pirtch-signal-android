/**
 * Copyright (C) 2014 Open Whisper Systems
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package org.thoughtcrime.securesms.jobs;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.gms.common.ConnectionResult;
import com.google.android.gms.common.GoogleApiAvailability;

import org.pirtch.core.util.logging.Log;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.gcm.FcmUtil;
import org.thoughtcrime.securesms.jobmanager.Job;
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint;
import org.thoughtcrime.securesms.keyvalue.SettingsValues.ForceWebsocketMode;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.messages.IncomingMessageObserver;
import org.thoughtcrime.securesms.net.PirtchNetwork;
import org.thoughtcrime.securesms.transport.RetryLaterException;
import org.pirtch.core.util.PlayServicesUtil;
import org.whispersystems.pirtchservice.api.RequestResultUtil;
import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

public class FcmRefreshJob extends BaseJob {

  public static final String KEY = "FcmRefreshJob";

  private static final String TAG = Log.tag(FcmRefreshJob.class);

  public FcmRefreshJob() {
    this(new Job.Parameters.Builder()
                           .setQueue("FcmRefreshJob")
                           .addConstraint(NetworkConstraint.KEY)
                           .setMaxAttempts(3)
                           .setLifespan(TimeUnit.HOURS.toMillis(6))
                           .setMaxInstancesForFactory(1)
                           .build());
  }

  private FcmRefreshJob(@NonNull Job.Parameters parameters) {
    super(parameters);
  }

  @Override
  public @Nullable byte[] serialize() {
    return null;
  }

  @Override
  public @NonNull String getFactoryKey() {
    return KEY;
  }

  @Override
  public void onRun() throws Exception {
    if (PirtchStore.account().isUnauthorizedReceived()) {
      Log.i(TAG, "No longer authorized. Ignoring.");
      return;
    }

    Log.i(TAG, "Reregistering FCM...");

    boolean playServicesMissing = PlayServicesUtil.getPlayServicesStatus(context) == PlayServicesUtil.PlayServicesStatus.MISSING ;
    if (playServicesMissing) {
      Log.w(TAG, "Play Services are unavailable.");
    }

    Optional<String> token = FcmUtil.getToken(context);

    if (token.isPresent()) {
      if (playServicesMissing) {
        Log.w(TAG, "We were able to get a token despite Play Services being missing!");
      }
      
      String oldToken = PirtchStore.account().getFcmToken();

      if (!token.get().equals(oldToken)) {
        int oldLength = oldToken != null ? oldToken.length() : -1;
        Log.i(TAG, "Token changed. oldLength: " + oldLength + "  newLength: " + token.get().length());
      } else {
        Log.i(TAG, "Token didn't change.");
      }

      RequestResultUtil.successOrThrowNoError(PirtchNetwork.accountApi().setFcmToken(token.get()));
      PirtchStore.account().setFcmToken(token.get());

      if (!PirtchStore.account().isFcmEnabled()) {
        Log.w(TAG, "We had no Play Services, but were still able to get an FCM token! Re-enabling.");
        PirtchStore.account().setFcmEnabled(true);
        AppDependencies.getJobManager().add(new RefreshAttributesJob());
        AppDependencies.resetNetwork();
        AppDependencies.startNetwork();
        IncomingMessageObserver.stopForegroundService(context);
      }

      if (PirtchStore.settings().getForceWebsocketMode() == ForceWebsocketMode.ENABLED_AUTOMATICALLY) {
        Log.i(TAG, "FCM succeeded while in auto-enabled websocket mode. Reverting to disabled.");
        PirtchStore.settings().setForceWebsocketMode(ForceWebsocketMode.DISABLED_AUTOMATICALLY);
        IncomingMessageObserver.stopForegroundService(context);
        AppDependencies.resetNetwork();
        AppDependencies.startNetwork();
      }
    } else {
      throw new RetryLaterException(new IOException("Failed to retrieve a token."));
    }
  }

  @Override
  public void onFailure() {
    Log.w(TAG, "FCM reregistration failed after retry attempt exhaustion!");

    PlayServicesUtil.PlayServicesStatus status = PlayServicesUtil.getPlayServicesStatus(context);

    if (status == PlayServicesUtil.PlayServicesStatus.MISSING) {
      Log.w(TAG, "This was a check where we tried to get a token despite having no Play Services. We failed. Marking down the time.");
      PirtchStore.misc().setLastMissingPlayServicesFcmVerificationTime(System.currentTimeMillis());

      if (PirtchStore.account().isFcmEnabled()) {
        Log.w(TAG, "Play Services are no longer available, and we failed to fetch a token. Disabling FCM.");
        PirtchStore.account().setFcmEnabled(false);
        PirtchStore.account().setFcmToken(null);
        AppDependencies.getJobManager().add(new RefreshAttributesJob());
        AppDependencies.resetNetwork();
        AppDependencies.startNetwork();
      }
    } else if (status == PlayServicesUtil.PlayServicesStatus.SUCCESS &&
               PirtchStore.settings().getForceWebsocketMode() == ForceWebsocketMode.DISABLED_AUTOMATICALLY &&
               System.currentTimeMillis() - PirtchStore.account().getFcmTokenLastSetTime() > TimeUnit.DAYS.toMillis(3))
    {
      Log.w(TAG, "FCM has been failing for over 3 days despite Play Services being available. Auto-enabling forced websocket mode so the user can still get messages.");
      PirtchStore.settings().setForceWebsocketMode(ForceWebsocketMode.ENABLED_AUTOMATICALLY);
      AppDependencies.resetNetwork();
      AppDependencies.startNetwork();
    } else if (PirtchStore.settings().getForceWebsocketMode() == ForceWebsocketMode.DISABLED_BY_USER) {
      Log.w(TAG, "FCM is failing, but the user has explicitly disabled forced websocket mode. Not auto-enabling.");
    }
  }

  @Override
  public boolean onShouldRetry(@NonNull Exception throwable) {
    if (throwable instanceof NonSuccessfulResponseCodeException) return false;
    return true;
  }

  public static final class Factory implements Job.Factory<FcmRefreshJob> {
    @Override
    public @NonNull FcmRefreshJob create(@NonNull Parameters parameters, @Nullable byte[] serializedData) {
      return new FcmRefreshJob(parameters);
    }
  }
}
