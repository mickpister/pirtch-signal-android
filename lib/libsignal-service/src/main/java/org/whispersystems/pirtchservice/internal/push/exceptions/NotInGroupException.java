package org.whispersystems.pirtchservice.internal.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public final class NotInGroupException extends NonSuccessfulResponseCodeException {
  public NotInGroupException() {
    super(403);
  }
}
