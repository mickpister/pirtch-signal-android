package org.pirtch.imageeditor.app;

import android.app.Application;

import org.pirtch.core.util.logging.AndroidLogger;
import org.pirtch.core.util.logging.Log;

public class ImageEditorApplication extends Application {
  @Override
  public void onCreate() {
    super.onCreate();
    Log.initialize(AndroidLogger.INSTANCE);
  }
}
