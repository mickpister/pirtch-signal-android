package org.whispersystems.pirtchservice.api.push.exceptions;

import org.pirtch.network.exceptions.NonSuccessfulResponseCodeException;

/**
 * An exception indicating that the server believes the number provided is 'impossible', meaning it fails the most basic libphonenumber checks.
 */
public class ImpossiblePhoneNumberException extends NonSuccessfulResponseCodeException {
  public ImpossiblePhoneNumberException() {
    super(400);
  }
}
