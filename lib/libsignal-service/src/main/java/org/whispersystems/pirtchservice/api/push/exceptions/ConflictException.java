package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

/**
 * Represents a 409 http conflict error.
 */
public class ConflictException extends NonSuccessfulResponseCodeException {
  public ConflictException() {
    super(409, "Conflict");
  }
}
