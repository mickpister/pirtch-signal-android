package org.whispersystems.pirtchservice.internal.push.http;


import org.whispersystems.pirtchservice.api.crypto.DigestingOutputStream;

import java.io.IOException;
import java.io.OutputStream;

public interface OutputStreamFactory {

  public DigestingOutputStream createFor(OutputStream wrap) throws IOException;

}
