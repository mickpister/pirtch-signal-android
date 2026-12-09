package org.whispersystems.pirtchservice.internal.push.http;

/**
 * Used to communicate to observers whether or not something is canceled.
 */
public interface CancelationPirtch {
  boolean isCanceled();
}
