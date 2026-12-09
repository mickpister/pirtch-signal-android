package org.pirtch.camera.demo

import android.app.Application
import android.content.Context
import com.bumptech.glide.Glide
import com.bumptech.glide.Registry
import org.pirtch.camera.CameraDependencies
import org.pirtch.core.util.logging.AndroidLogger
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.mms.PirtchGlideModule
import org.thoughtcrime.securesms.mms.RegisterGlideComponents

/**
 * Application class for the camera demo.
 */
class CameraDemoApplication : Application() {
  override fun onCreate() {
    super.onCreate()

    Log.initialize(AndroidLogger)
    PirtchGlideModule.registerGlideComponents = object : RegisterGlideComponents {
      override fun registerComponents(context: Context, glide: Glide, registry: Registry) {
      }
    }

    CameraDependencies.init(
      this,
      object : CameraDependencies.Provider {
        override fun isStoriesFeatureEnabled(): Boolean = false
      }
    )
  }
}
