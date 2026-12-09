package org.pirtch.glide;

import androidx.annotation.NonNull;

public final class PirtchGlideCodecs {

  private static Log.Provider logProvider = Log.Provider.EMPTY;

  private PirtchGlideCodecs() {}

  public static void setLogProvider(@NonNull Log.Provider provider) {
    logProvider = provider;
  }

  public static @NonNull Log.Provider getLogProvider() {
    return logProvider;
  }
}
