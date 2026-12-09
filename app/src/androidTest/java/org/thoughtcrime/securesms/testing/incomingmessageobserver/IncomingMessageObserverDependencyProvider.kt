package org.thoughtcrime.securesms.testing.incomingmessageobserver

import android.app.Application
import org.pirtch.benchmark.setup.BenchmarkMessageApiV2
import org.pirtch.benchmark.setup.NoOpJob
import org.pirtch.core.util.UptimeSleepTimer
import org.signal.libsignal.net.Network
import org.pirtch.network.api.MessageApiV2
import org.pirtch.network.config.PirtchServiceConfiguration
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.dependencies.ApplicationDependencyProvider
import org.thoughtcrime.securesms.dependencies.InstrumentationApplicationDependencyProvider
import org.thoughtcrime.securesms.jobmanager.JobManager
import org.thoughtcrime.securesms.jobs.JobManagerFactories
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.internal.websocket.BenchmarkWebSocketConnection
import java.util.function.Supplier
import kotlin.time.Duration.Companion.seconds

/**
 * Dependency provider used by [org.thoughtcrime.securesms.IncomingMessageObserverInstrumentationApplicationContext].
 * Composes [InstrumentationApplicationDependencyProvider] (so existing mocks for the account /
 * archive / donations / billing APIs are reused) and overrides:
 *
 * - the auth and unauth websocket factories with [BenchmarkWebSocketConnection], so tests can
 *   inject encrypted envelopes through the real ingest pipeline;
 * - the job manager, swapping the startup network jobs handled by [NoOpJob.replaceFactories]
 *   to no-ops so they can't fire against unstubbed mocks during a test.
 */
class IncomingMessageObserverDependencyProvider(
  private val application: Application,
  default: ApplicationDependencyProvider
) : AppDependencies.Provider by InstrumentationApplicationDependencyProvider(application, default) {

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
