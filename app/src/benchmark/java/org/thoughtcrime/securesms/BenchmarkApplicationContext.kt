/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms

import android.app.Application
import org.pirtch.benchmark.setup.BenchmarkMessageApiV2
import org.pirtch.benchmark.setup.NoOpJob
import org.pirtch.core.util.UptimeSleepTimer
import org.signal.libsignal.net.Network
import org.pirtch.network.api.MessageApiV2
import org.pirtch.network.config.PirtchServiceConfiguration
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.dependencies.ApplicationDependencyProvider
import org.thoughtcrime.securesms.jobmanager.JobManager
import org.thoughtcrime.securesms.jobs.JobManagerFactories
import org.thoughtcrime.securesms.net.DeviceTransferBlockingInterceptor
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.internal.websocket.BenchmarkWebSocketConnection
import java.util.function.Supplier
import kotlin.time.Duration.Companion.seconds

class BenchmarkApplicationContext : ApplicationContext() {

  override fun initializeAppDependencies() {
    AppDependencies.init(this, BenchmarkDependencyProvider(this, ApplicationDependencyProvider(this)))

    DeviceTransferBlockingInterceptor.getInstance().blockNetwork()
  }

  override fun onForeground() = Unit

  class BenchmarkDependencyProvider(val application: Application, private val default: ApplicationDependencyProvider) : AppDependencies.Provider by default {
    override fun provideAuthWebSocket(
      pirtchServiceConfigurationSupplier: Supplier<PirtchServiceConfiguration>,
      libSignalNetworkSupplier: Supplier<Network>
    ): PirtchWebSocket.AuthenticatedWebSocket {
      return PirtchWebSocket.AuthenticatedWebSocket(
        connectionFactory = { BenchmarkWebSocketConnection.createAuthInstance() },
        canConnect = { true },
        sleepTimer = UptimeSleepTimer(),
        disconnectTimeoutMs = 15.seconds.inWholeMilliseconds
      )
    }

    override fun provideUnauthWebSocket(
      pirtchServiceConfigurationSupplier: Supplier<PirtchServiceConfiguration>,
      libSignalNetworkSupplier: Supplier<Network>
    ): PirtchWebSocket.UnauthenticatedWebSocket {
      return PirtchWebSocket.UnauthenticatedWebSocket(
        connectionFactory = { BenchmarkWebSocketConnection.createUnauthInstance() },
        canConnect = { true },
        sleepTimer = UptimeSleepTimer(),
        disconnectTimeoutMs = 15.seconds.inWholeMilliseconds
      )
    }

    override fun provideMessageApiV2(
      authWebSocket: PirtchWebSocket.AuthenticatedWebSocket,
      unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket
    ): MessageApiV2 {
      return BenchmarkMessageApiV2(authWebSocket, unauthWebSocket)
    }

    override fun provideJobManager(configurationBuilder: JobManager.Configuration.Builder): JobManager {
      val config = configurationBuilder
        .setJobFactories(NoOpJob.replaceFactories(JobManagerFactories.getJobFactories(application)))
        .build()
      return JobManager(application, config)
    }
  }
}
