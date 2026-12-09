package org.whispersystems.pirtchservice.api.profiles;

import org.signal.libsignal.zkgroup.profiles.ExpiringProfileKeyCredential;

import java.util.Optional;


public final class ProfileAndCredential {

  private final PirtchServiceProfile                   profile;
  private final PirtchServiceProfile.RequestType       requestType;
  private final Optional<ExpiringProfileKeyCredential> expiringProfileKeyCredential;

  public ProfileAndCredential(PirtchServiceProfile profile,
                              PirtchServiceProfile.RequestType requestType,
                              Optional<ExpiringProfileKeyCredential> expiringProfileKeyCredential)
  {
    this.profile                      = profile;
    this.requestType                  = requestType;
    this.expiringProfileKeyCredential = expiringProfileKeyCredential;
  }

  public PirtchServiceProfile getProfile() {
    return profile;
  }

  public PirtchServiceProfile.RequestType getRequestType() {
    return requestType;
  }

  public Optional<ExpiringProfileKeyCredential> getExpiringProfileKeyCredential() {
    return expiringProfileKeyCredential;
  }
}
