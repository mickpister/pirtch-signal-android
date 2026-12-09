/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */
package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public class ExpectationFailedException extends NonSuccessfulResponseCodeException {
  public ExpectationFailedException() {
    super(417);
  }
}
