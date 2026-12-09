package org.whispersystems.pirtchservice.internal.push.http;

import org.whispersystems.pirtchservice.api.messages.SendMessageResult;

/**
 * Used to let a listener know when each individual send in a collection of sends has been completed.
 */
public interface PartialSendCompleteListener {
  void onPartialSendComplete(SendMessageResult result);
}
