package org.whispersystems.pirtchservice.api;

import org.signal.libsignal.protocol.state.SignalProtocolStore;

/**
 * And extension of the normal protocol store interface that has additional methods that are needed
 * in the service layer, but not the protocol layer.
 */
public interface PirtchServiceAccountDataStore extends SignalProtocolStore,
                                                       PirtchServicePreKeyStore,
                                                       PirtchServiceSessionStore,
                                                       PirtchServiceSenderKeyStore,
                                                       PirtchServiceKyberPreKeyStore {
  /**
   * @return True if the user has linked devices, otherwise false.
   */
  boolean isMultiDevice();

  /**
   * Update whether the user has linked devices.
   */
  void setMultiDevice(boolean isMultiDevice);
}
