package org.whispersystems.pirtchservice.internal.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public final class GroupExistsException extends NonSuccessfulResponseCodeException {
  public GroupExistsException() {
    super(409);
  }
}
