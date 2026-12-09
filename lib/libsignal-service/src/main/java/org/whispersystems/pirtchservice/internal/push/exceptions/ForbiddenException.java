package org.whispersystems.pirtchservice.internal.push.exceptions;


import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

import java.util.Optional;

public final class ForbiddenException extends NonSuccessfulResponseCodeException {
  private Optional<String> reason;

  public ForbiddenException() {
    this(Optional.empty());
  }

  public ForbiddenException(Optional<String> reason) {
    super(403);
    this.reason = reason;
  }

  public Optional<String> getReason() {
    return reason;
  }
}
