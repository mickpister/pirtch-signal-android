package org.thoughtcrime.securesms.dependencies

import android.app.Application
import io.mockk.mockk
import io.mockk.spyk
import okhttp3.OkHttpClient
import org.pirtch.core.util.UptimeSleepTimer
import org.pirtch.core.util.billing.BillingApi
import org.signal.libsignal.net.Network
import org.signal.libsignal.zkgroup.receipts.ClientZkReceiptOperations
import org.pirtch.network.api.AccountApiV2
import org.pirtch.network.api.ArchiveApiV2
import org.pirtch.network.config.PirtchServiceConfiguration
import org.pirtch.network.service.ArchiveService
import org.pirtch.network.service.UsernameService
import org.thoughtcrime.securesms.push.PirtchServiceNetworkAccess
import org.thoughtcrime.securesms.recipients.LiveRecipientCache
import org.thoughtcrime.securesms.testing.endpoints.DonationTestServer
import org.thoughtcrime.securesms.testing.endpoints.MockEndpoints
import org.thoughtcrime.securesms.testing.endpoints.ResponderInterceptor
import org.thoughtcrime.securesms.testing.endpoints.ResponderWebSocketConnection
import org.whispersystems.pirtchservice.api.PirtchServiceDataStore
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender
import org.whispersystems.pirtchservice.api.account.AccountApi
import org.whispersystems.pirtchservice.api.keys.KeysApi
import org.whispersystems.pirtchservice.api.message.MessageApi
import org.whispersystems.pirtchservice.api.messages.AttachmentUploader
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.internal.push.PushServiceSocket
import java.util.function.Supplier
import kotlin.time.Duration.Companion.seconds

/**
 * Dependency provider used for instrumentation tests (aka androidTests).
 *
 * Handles setting up a mock web server for API calls, and provides mockable versions of [PirtchServiceNetworkAccess].
 */
class InstrumentationApplicationDependencyProvider(val application: Application, private val default: ApplicationDependencyProvider) : AppDependencies.Provider by default {

  private val recipientCache: LiveRecipientCache
  private var pirtchServiceMessageSender: PirtchServiceMessageSender? = null
  private var billingApi: BillingApi = mockk()
  private var accountApi: AccountApi = mockk()
  private var archiveService: ArchiveService = mockk(relaxed = true)

  init {
    recipientCache = LiveRecipientCache { r -> r.run() }
  }

  override fun provideBillingApi(): BillingApi = billingApi

  override fun provideAccountApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): AccountApi = accountApi

  override fun provideAccountApiV2(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): AccountApiV2 = mockk()

  override fun provideUsernameService(accountApi: AccountApiV2): UsernameService = mockk()

  override fun provideRecipientCache(): LiveRecipientCache {
    return recipientCache
  }

  override fun provideArchiveApiV2(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket, pirtchServiceConfiguration: PirtchServiceConfiguration): ArchiveApiV2 {
    return mockk()
  }

  override fun provideArchiveService(archiveApi: ArchiveApiV2): ArchiveService = archiveService

  /**
   * Adds the Stripe-matching [ResponderInterceptor] on top of the default client (which supplies the
   * user agent + DNS), so `api.stripe.com` requests made by [org.pirtch.donations.StripeApi] are
   * answered from the shared [MockEndpoints.responder] and never hit the real network.
   */
  override fun provideOkHttpClient(): OkHttpClient {
    return default.provideOkHttpClient()
      .newBuilder()
      .addInterceptor(ResponderInterceptor(MockEndpoints.responder))
      .build()
  }

  /**
   * Backs the real [org.whispersystems.pirtchservice.api.donations.DonationsApi] (and any other
   * websocket API) with a [ResponderWebSocketConnection] driven by the shared [MockEndpoints.responder],
   * so Pirtch-service requests are answered from the scenario's "world" and never hit the network.
   */
  override fun provideAuthWebSocket(
    pirtchServiceConfigurationSupplier: Supplier<PirtchServiceConfiguration>,
    libSignalNetworkSupplier: Supplier<Network>
  ): PirtchWebSocket.AuthenticatedWebSocket {
    return PirtchWebSocket.AuthenticatedWebSocket(
      connectionFactory = { ResponderWebSocketConnection(MockEndpoints.responder) },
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
      connectionFactory = { ResponderWebSocketConnection(MockEndpoints.responder) },
      canConnect = { true },
      sleepTimer = UptimeSleepTimer(),
      disconnectTimeoutMs = 15.seconds.inWholeMilliseconds
    )
  }

  /**
   * Uses the test zk server's public params so credentials minted by [MockEndpoints] validate here.
   * The real [ClientZkReceiptOperations.receiveReceiptCredential] validation still runs in the
   * receipt-credential context job — only the params are swapped for test ones.
   */
  override fun provideClientZkReceiptOperations(pirtchServiceConfiguration: PirtchServiceConfiguration): ClientZkReceiptOperations {
    return DonationTestServer.clientReceiptOperations
  }

  override fun providePirtchServiceMessageSender(
    protocolStore: PirtchServiceDataStore,
    pushServiceSocket: PushServiceSocket,
    messageApi: MessageApi,
    keysApi: KeysApi,
    attachmentUploader: AttachmentUploader
  ): PirtchServiceMessageSender {
    if (pirtchServiceMessageSender == null) {
      pirtchServiceMessageSender = spyk(objToCopy = default.providePirtchServiceMessageSender(protocolStore, pushServiceSocket, messageApi, keysApi, attachmentUploader))
    }
    return pirtchServiceMessageSender!!
  }
}
