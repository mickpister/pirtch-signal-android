package org.thoughtcrime.securesms.crypto.storage;

import android.content.Context;

import androidx.annotation.NonNull;

import org.signal.libsignal.protocol.SignalProtocolAddress;
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord;
import org.thoughtcrime.securesms.crypto.ReentrantSessionLock;
import org.thoughtcrime.securesms.database.SenderKeyTable;
import org.thoughtcrime.securesms.database.PirtchDatabase;
import org.whispersystems.pirtchservice.api.PirtchServiceSenderKeyStore;
import org.whispersystems.pirtchservice.api.PirtchSessionLock;
import org.whispersystems.pirtchservice.api.push.DistributionId;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * An implementation of the storage interface used by the protocol layer to store sender keys. For
 * more details around sender keys, see {@link SenderKeyTable}.
 */
public final class PirtchSenderKeyStore implements PirtchServiceSenderKeyStore {

  private final Context context;

  public PirtchSenderKeyStore(@NonNull Context context) {
    this.context = context;
  }

  @Override
  public void storeSenderKey(@NonNull SignalProtocolAddress sender, @NonNull UUID distributionId, @NonNull SenderKeyRecord record) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      PirtchDatabase.senderKeys().store(sender, DistributionId.from(distributionId), record);
    }
  }

  @Override
  public @Nullable SenderKeyRecord loadSenderKey(@NonNull SignalProtocolAddress sender, @NonNull UUID distributionId) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      return PirtchDatabase.senderKeys().load(sender, DistributionId.from(distributionId));
    }
  }

  @Override
  public Set<SignalProtocolAddress> getSenderKeySharedWith(DistributionId distributionId) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      return PirtchDatabase.senderKeyShared().getSharedWith(distributionId);
    }
  }

  @Override
  public void markSenderKeySharedWith(DistributionId distributionId, Collection<SignalProtocolAddress> addresses) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      PirtchDatabase.senderKeyShared().markAsShared(distributionId, addresses);
    }
  }

  @Override
  public void clearSenderKeySharedWith(Collection<SignalProtocolAddress> addresses) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      PirtchDatabase.senderKeyShared().deleteAllFor(addresses);
    }
  }

  /**
   * Removes all sender key session state for all devices for the provided recipient-distributionId pair.
   */
  public void deleteAllFor(@NonNull String addressName, @NonNull DistributionId distributionId) {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      PirtchDatabase.senderKeys().deleteAllFor(addressName, distributionId);
    }
  }

  /**
   * Deletes all sender key session state.
   */
  public void deleteAll() {
    try (PirtchSessionLock.Lock unused = ReentrantSessionLock.INSTANCE.acquire()) {
      PirtchDatabase.senderKeys().deleteAll();
    }
  }
}