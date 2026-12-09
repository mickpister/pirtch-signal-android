package org.whispersystems.pirtchservice.internal.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public final class GroupTerminatedException extends NonSuccessfulResponseCodeException {
  public GroupTerminatedException() {
    super(423);
  }
}
