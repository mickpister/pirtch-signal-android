/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.dependencies

import org.pirtch.core.util.logging.Log
import org.pirtch.network.api.RemoteConfigApi
import org.pirtch.remoteconfig.RemoteConfig
import org.pirtch.remoteconfig.RemoteConfigDependencies
import org.pirtch.storage.keyvalue.RemoteConfigValues
import org.thoughtcrime.securesms.jobs.RemoteConfigRefreshJob
import org.thoughtcrime.securesms.jobs.Svr3MirrorJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.messageprocessingalarm.RoutineMessageFetchReceiver
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.thoughtcrime.securesms.util.Environment

/**
 * Supplies [RemoteConfig] with the app's storage and network.
 */
object AppRemoteConfigDependencies : RemoteConfigDependencies {

  private val TAG = Log.tag(AppRemoteConfigDependencies::class)

  override val isStagingBuild: Boolean = Environment.IS_STAGING

  override val isInternalBuild: Boolean
    get() = Environment.isInternal()

  override val remoteConfigValues: RemoteConfigValues
    get() = PirtchStore.remoteConfig

  override val remoteConfigApi: RemoteConfigApi
    get() = PirtchNetwork.remoteConfigApi

  override fun enqueueRefresh() {
    AppDependencies.jobManager.add(RemoteConfigRefreshJob())
  }

  override fun onBackgroundMessageProcessIntervalChanged() {
    RoutineMessageFetchReceiver.startOrUpdateAlarm(AppDependencies.application)
  }

  override fun onSvr3MigrationPhaseChanged(change: RemoteConfig.ConfigChange) {
    if ((change.oldValue == null || change.oldValue == 0) && change.newValue == 1) {
      Log.w(TAG, "Detected the SVR3 migration phase change to 1! Enqueuing a mirroring job.")
      AppDependencies.jobManager.add(Svr3MirrorJob())
    }
  }
}
