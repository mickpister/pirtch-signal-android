package org.whispersystems.pirtchservice.api.crypto;

import org.signal.libsignal.protocol.InvalidKeyException;
import org.signal.libsignal.protocol.SessionBuilder;
import org.signal.libsignal.protocol.UntrustedIdentityException;
import org.signal.libsignal.protocol.state.PreKeyBundle;
import org.whispersystems.pirtchservice.api.PirtchSessionLock;

/**
 * A thread-safe wrapper around {@link SessionBuilder}.
 */
public class PirtchSessionBuilder {

  private final PirtchSessionLock lock;
  private final SessionBuilder    builder;

  public PirtchSessionBuilder(PirtchSessionLock lock, SessionBuilder builder) {
    this.lock    = lock;
    this.builder = builder;
  }

  public void process(PreKeyBundle preKey) throws InvalidKeyException, UntrustedIdentityException {
    try (PirtchSessionLock.Lock unused = lock.acquire()) {
      builder.process(preKey);
    }
  }
}
