package org.whispersystems.pirtchservice.internal.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public final class GroupNotFoundException extends NonSuccessfulResponseCodeException {
  public GroupNotFoundException() {
    super(404);
  }
}
