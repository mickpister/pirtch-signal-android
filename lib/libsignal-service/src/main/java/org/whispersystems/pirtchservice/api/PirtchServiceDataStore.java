package org.whispersystems.pirtchservice.api;

import org.pirtch.core.models.ServiceId;

import javax.annotation.Nullable;

/**
 * And extension of the normal protocol store interface that has additional methods that are needed
 * in the service layer, but not the protocol layer.
 */
public interface PirtchServiceDataStore {

  /**
   * @return A {@link PirtchServiceAccountDataStore} for the specified account.
   */
  PirtchServiceAccountDataStore get(ServiceId accountIdentifier);

  /**
   * @return A {@link PirtchServiceAccountDataStore} for the ACI account.
   */
  PirtchServiceAccountDataStore aci();

  /**
   * @return A {@link PirtchServiceAccountDataStore} for the PNI account. Throws if the account has no PNI, so only use this on paths that require a phone
   *         number. Otherwise, use {@link #pniOrNull()}.
   */
  PirtchServiceAccountDataStore pni();

  /**
   * @return A {@link PirtchServiceAccountDataStore} for the PNI account, or null if the account has no PNI.
   */
  @Nullable PirtchServiceAccountDataStore pniOrNull();

  /**
   * @return True if the user has linked devices, otherwise false.
   */
  boolean isMultiDevice();
}
