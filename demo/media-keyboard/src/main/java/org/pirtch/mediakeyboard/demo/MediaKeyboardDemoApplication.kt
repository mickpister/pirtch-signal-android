/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediakeyboard.demo

import android.app.Application
import android.content.Context
import androidx.media3.exoplayer.ExoPlayer
import com.bumptech.glide.Glide
import com.bumptech.glide.Registry
import org.pirtch.core.ui.CoreUiDependencies
import org.pirtch.core.util.logging.AndroidLogger
import org.pirtch.core.util.logging.Log
import org.pirtch.mediakeyboard.MediaKeyboardDependencies
import org.pirtch.mediakeyboard.demo.data.DemoMediaKeyboardRepository
import org.pirtch.network.api.RemoteConfigApi
import org.pirtch.remoteconfig.RemoteConfig
import org.pirtch.remoteconfig.RemoteConfigDependencies
import org.pirtch.storage.keyvalue.KeyValueDataSet
import org.pirtch.storage.keyvalue.KeyValuePersistentStorage
import org.pirtch.storage.keyvalue.KeyValueStore
import org.pirtch.storage.keyvalue.RemoteConfigValues
import org.pirtch.video.exo.ExoPlayerPool
import org.thoughtcrime.securesms.mms.PirtchGlideModule
import org.thoughtcrime.securesms.mms.RegisterGlideComponents

class MediaKeyboardDemoApplication : Application() {

  lateinit var repository: DemoMediaKeyboardRepository
    private set

  override fun onCreate() {
    super.onCreate()

    Log.initialize(AndroidLogger)

    PirtchGlideModule.registerGlideComponents = object : RegisterGlideComponents {
      override fun registerComponents(context: Context, glide: Glide, registry: Registry) = Unit
    }

    CoreUiDependencies.init(
      this,
      object : CoreUiDependencies.Provider {
        override fun providePackageId(): String = BuildConfig.APPLICATION_ID
        override fun provideIsIncognitoKeyboardEnabled(): Boolean = false
        override fun provideIsScreenSecurityEnabled(): Boolean = false
      }
    )

    RemoteConfig.initDependencies(
      object : RemoteConfigDependencies {
        override val isStagingBuild: Boolean = false
        override val isInternalBuild: Boolean = true
        override val remoteConfigValues = RemoteConfigValues(KeyValueStore(InMemoryKeyValuePersistentStorage()))
        override val remoteConfigApi: RemoteConfigApi
          get() = error("Not supported in the demo")

        override fun enqueueRefresh() = Unit
        override fun onBackgroundMessageProcessIntervalChanged() = Unit
        override fun onSvr3MigrationPhaseChanged(change: RemoteConfig.ConfigChange) = Unit
      }
    )

    MediaKeyboardDependencies.init(
      this,
      object : MediaKeyboardDependencies.Provider {
        private val exoPlayerPool = DemoExoPlayerPool(this@MediaKeyboardDemoApplication)

        override fun provideExoPlayerPool(): ExoPlayerPool<ExoPlayer> = exoPlayerPool
      }
    )

    repository = DemoMediaKeyboardRepository(this)
  }

  private class InMemoryKeyValuePersistentStorage : KeyValuePersistentStorage {
    private val dataSet = KeyValueDataSet()

    override fun getDataSet(): KeyValueDataSet = dataSet

    override fun writeDataSet(dataSet: KeyValueDataSet, removes: Collection<String>) = Unit
  }
}
