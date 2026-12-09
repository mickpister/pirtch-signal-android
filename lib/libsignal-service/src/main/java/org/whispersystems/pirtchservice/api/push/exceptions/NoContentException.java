/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */

package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

public class NoContentException extends NonSuccessfulResponseCodeException {
  public NoContentException(String s) {
    super(204, s);
  }
}
