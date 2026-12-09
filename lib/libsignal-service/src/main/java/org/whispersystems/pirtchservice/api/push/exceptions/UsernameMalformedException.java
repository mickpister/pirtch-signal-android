package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public class UsernameMalformedException extends NonSuccessfulResponseCodeException {
  public UsernameMalformedException() {
    super(400);
  }
}
