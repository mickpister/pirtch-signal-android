package org.thoughtcrime.securesms.megaphone;

import org.thoughtcrime.securesms.keyvalue.PirtchStore;

final class PirtchPinReminderSchedule implements MegaphoneSchedule {

  @Override
  public boolean shouldDisplay(int seenCount, long lastSeen, long firstVisible, long currentTime) {
    if (PirtchStore.svr().hasOptedOut()) {
      return false;
    }

    if (!PirtchStore.svr().hasPin()) {
      return false;
    }

    if (PirtchStore.account().isLinkedDevice()) {
      return false;
    }

    if (!PirtchStore.pin().arePinRemindersEnabled()) {
      return false;
    }

    if (!PirtchStore.account().isRegistered()) {
      return false;
    }

    if (PirtchStore.account().isLinkedDevice()) {
      return false;
    }

    long lastReminderTime = PirtchStore.pin().getLastReminderTime();
    long interval         = PirtchStore.pin().getNextReminderInterval();

    return currentTime - lastReminderTime >= interval;
  }
}
