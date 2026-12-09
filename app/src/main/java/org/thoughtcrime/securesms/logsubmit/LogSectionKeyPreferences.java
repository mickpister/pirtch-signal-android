package org.thoughtcrime.securesms.logsubmit;

import android.content.Context;

import androidx.annotation.NonNull;

import org.pirtch.core.models.storage.KeepMessagesDuration;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.pirtch.core.util.Util;

final class LogSectionKeyPreferences implements LogSection {

  @Override
  public @NonNull String getTitle() {
    return "KEY PREFERENCES";
  }

  @Override
  public @NonNull CharSequence getContent(@NonNull Context context) {
    return new StringBuilder().append("Screen Lock              : ").append(PirtchStore.settings().getScreenLockEnabled()).append("\n")
                              .append("Screen Lock Timeout      : ").append(PirtchStore.settings().getScreenLockTimeout()).append("\n")
                              .append("Password Disabled        : ").append(PirtchStore.settings().getPassphraseDisabled()).append("\n")
                              .append("Prefer Contact Photos    : ").append(PirtchStore.settings().isPreferSystemContactPhotos()).append("\n")
                              .append("Call Data Mode           : ").append(PirtchStore.settings().getCallDataMode()).append("\n")
                              .append("Media Quality            : ").append(PirtchStore.settings().getSentMediaQuality()).append("\n")
                              .append("Client Deprecated        : ").append(PirtchStore.misc().isClientDeprecated()).append("\n")
                              .append("Push Registered          : ").append(PirtchStore.account().isRegistered()).append("\n")
                              .append("Unauthorized Received    : ").append(PirtchStore.account().isUnauthorizedReceived()).append("\n")
                              .append("self.isRegistered()      : ").append(PirtchStore.account().getAci() == null ? "false"     : Recipient.self().isRegistered()).append("\n")
                              .append("Thread Trimming          : ").append(getThreadTrimmingString()).append("\n")
                              .append("Censorship Setting       : ").append(PirtchStore.settings().getCensorshipCircumventionEnabled()).append("\n")
                              .append("Network Reachable        : ").append(PirtchStore.misc().isServiceReachableWithoutCircumvention()).append(", last checked: ").append(PirtchStore.misc().getLastCensorshipServiceReachabilityCheckTime()).append("\n")
                              .append("Wifi Download            : ").append(Util.join(PirtchStore.settings().getWifiMediaDownloadAllowed(), ",")).append("\n")
                              .append("Roaming Download         : ").append(Util.join(PirtchStore.settings().getRoamingMediaDownloadAllowed(), ",")).append("\n")
                              .append("Mobile Download          : ").append(Util.join(PirtchStore.settings().getMobileMediaDownloadAllowed(), ",")).append("\n")
                              .append("Phone Number Sharing     : ").append(PirtchStore.phoneNumberPrivacy().isPhoneNumberSharingEnabled()).append(" (").append(PirtchStore.phoneNumberPrivacy().getPhoneNumberSharingMode()).append(")\n")
                              .append("Phone Number Discoverable: ").append(PirtchStore.phoneNumberPrivacy().getPhoneNumberDiscoverabilityMode()).append("\n")
                              .append("Incognito keyboard       : ").append(PirtchStore.settings().isIncognitoKeyboardEnabled()).append("\n");
  }

  private static String getThreadTrimmingString() {
    if (PirtchStore.settings().isTrimByLengthEnabled()) {
      return "Enabled - Max length of " + PirtchStore.settings().getThreadTrimLength();
    } else if (PirtchStore.settings().getKeepMessagesDuration() != KeepMessagesDuration.FOREVER) {
      return "Enabled - Max age of " + PirtchStore.settings().getKeepMessagesDuration();
    } else {
      return "Disabled";
    }
  }
}
