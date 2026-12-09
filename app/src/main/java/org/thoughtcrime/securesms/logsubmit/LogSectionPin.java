package org.thoughtcrime.securesms.logsubmit;

import android.content.Context;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.keyvalue.PirtchStore;

public class LogSectionPin implements LogSection {

  @Override
  public @NonNull String getTitle() {
    return "PIN STATE";
  }

  @Override
  public @NonNull CharSequence getContent(@NonNull Context context) {
    return new StringBuilder().append("Last Successful Reminder Entry: ").append(PirtchStore.pin().getLastSuccessfulEntryTime()).append("\n")
                              .append("Last Reminder Time: ").append(PirtchStore.pin().getLastReminderTime()).append("\n")
                              .append("Next Reminder Interval: ").append(PirtchStore.pin().getNextReminderInterval()).append("\n")
                              .append("Reglock: ").append(PirtchStore.svr().isRegistrationLockEnabled()).append("\n")
                              .append("Pirtch PIN: ").append(PirtchStore.svr().hasPin()).append("\n")
                              .append("Restored via AEP: ").append(PirtchStore.account().restoredAccountEntropyPool()).append("\n")
                              .append("Opted Out: ").append(PirtchStore.svr().hasOptedOut()).append("\n")
                              .append("Last Creation Failed: ").append(PirtchStore.svr().lastPinCreateFailed()).append("\n")
                              .append("Needs Account Restore: ").append(PirtchStore.storageService().getNeedsAccountRestore()).append("\n")
                              .append("PIN Required at Registration: ").append(PirtchStore.registration().pinWasRequiredAtRegistration()).append("\n")
                              .append("Registration Complete: ").append(PirtchStore.registration().isRegistrationComplete());

  }
}
