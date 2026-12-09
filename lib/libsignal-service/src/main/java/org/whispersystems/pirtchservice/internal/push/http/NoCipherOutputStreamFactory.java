package org.whispersystems.pirtchservice.internal.push.http;

import org.whispersystems.pirtchservice.api.crypto.DigestingOutputStream;
import org.whispersystems.pirtchservice.api.crypto.NoCipherOutputStream;

import java.io.OutputStream;

/**
 * See {@link NoCipherOutputStream}.
 */
public final class NoCipherOutputStreamFactory implements OutputStreamFactory {

  @Override
  public DigestingOutputStream createFor(OutputStream wrap) {
    return new NoCipherOutputStream(wrap);
  }
}
