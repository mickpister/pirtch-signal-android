/**
 * Copyright (C) 2014-2016 Open Whisper Systems
 *
 * Licensed according to the LICENSE file in this repository.
 */

package org.whispersystems.pirtchservice.api.messages.multidevice;


import org.whispersystems.pirtchservice.api.messages.PirtchServiceDataMessage;
import org.whispersystems.pirtchservice.api.messages.PirtchServiceEditMessage;
import org.whispersystems.pirtchservice.api.messages.PirtchServiceStoryMessage;
import org.whispersystems.pirtchservice.api.messages.PirtchServiceStoryMessageRecipient;
import org.pirtch.core.models.ServiceId;
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

public class SentTranscriptMessage {

  private final Optional<PirtchServiceAddress>          destination;
  private final long                                    timestamp;
  private final long                                    expirationStartTimestamp;
  private final Optional<PirtchServiceDataMessage>      message;
  private final Map<ServiceId, Boolean>                 unidentifiedStatusBySid;
  private final Set<ServiceId>                          recipients;
  private final boolean                                 isRecipientUpdate;
  private final Optional<PirtchServiceStoryMessage>     storyMessage;
  private final Set<PirtchServiceStoryMessageRecipient> storyMessageRecipients;
  private final Optional<PirtchServiceEditMessage>      editMessage;

  public SentTranscriptMessage(Optional<PirtchServiceAddress> destination,
                               long timestamp,
                               Optional<PirtchServiceDataMessage> message,
                               long expirationStartTimestamp,
                               Map<ServiceId, Boolean> unidentifiedStatus,
                               boolean isRecipientUpdate,
                               Optional<PirtchServiceStoryMessage> storyMessage,
                               Set<PirtchServiceStoryMessageRecipient> storyMessageRecipients,
                               Optional<PirtchServiceEditMessage> editMessage)
  {
    this.destination              = destination;
    this.timestamp                = timestamp;
    this.message                  = message;
    this.expirationStartTimestamp = expirationStartTimestamp;
    this.unidentifiedStatusBySid  = new HashMap<>(unidentifiedStatus);
    this.recipients               = unidentifiedStatus.keySet();
    this.isRecipientUpdate        = isRecipientUpdate;
    this.storyMessage             = storyMessage;
    this.storyMessageRecipients   = storyMessageRecipients;
    this.editMessage              = editMessage;
  }

  public Optional<PirtchServiceAddress> getDestination() {
    return destination;
  }

  public long getTimestamp() {
    return timestamp;
  }

  public long getExpirationStartTimestamp() {
    return expirationStartTimestamp;
  }

  public Optional<PirtchServiceDataMessage> getDataMessage() {
    return message;
  }

  public Optional<PirtchServiceEditMessage> getEditMessage() {
    return editMessage;
  }

  public Optional<PirtchServiceStoryMessage> getStoryMessage() {
    return storyMessage;
  }

  public Set<PirtchServiceStoryMessageRecipient> getStoryMessageRecipients() {
    return storyMessageRecipients;
  }

  public boolean isUnidentified(ServiceId serviceId) {
    return unidentifiedStatusBySid.getOrDefault(serviceId, false);
  }

  public Set<ServiceId> getRecipients() {
    return recipients;
  }

  public boolean isRecipientUpdate() {
    return isRecipientUpdate;
  }
}
