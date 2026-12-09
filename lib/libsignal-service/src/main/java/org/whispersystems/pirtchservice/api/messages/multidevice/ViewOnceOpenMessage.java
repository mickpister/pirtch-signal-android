package org.whispersystems.pirtchservice.api.messages.multidevice;

import org.pirtch.core.models.ServiceId;

public class ViewOnceOpenMessage {

  private final ServiceId sender;
  private final long      timestamp;

  public ViewOnceOpenMessage(ServiceId sender, long timestamp) {
    this.sender    = sender;
    this.timestamp = timestamp;
  }

  public long getTimestamp() {
    return timestamp;
  }

  public ServiceId getSender() {
    return sender;
  }

}
