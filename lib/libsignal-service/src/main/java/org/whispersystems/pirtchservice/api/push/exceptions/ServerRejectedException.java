package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

/**
 * Indicates the server has rejected the request and we should stop retrying.
 */
public class ServerRejectedException extends NonSuccessfulResponseCodeException {
  public ServerRejectedException() {
    super(508);
  }
}
