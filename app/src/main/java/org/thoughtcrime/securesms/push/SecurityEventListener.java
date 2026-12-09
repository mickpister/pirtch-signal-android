package org.thoughtcrime.securesms.push;

import android.content.Context;

import org.pirtch.core.util.logging.Log;
import org.thoughtcrime.securesms.crypto.SecurityEvent;
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender;
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress;

public class SecurityEventListener implements PirtchServiceMessageSender.EventListener {

  private static final String TAG = Log.tag(SecurityEventListener.class);

  private final Context context;

  public SecurityEventListener(Context context) {
    this.context = context.getApplicationContext();
  }

  @Override
  public void onSecurityEvent(PirtchServiceAddress textSecureAddress) {
    SecurityEvent.broadcastSecurityUpdateEvent(context);
  }
}
