/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.dependencies

import android.app.Application
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.orNull
import org.pirtch.core.util.resettableLazy
import org.signal.libsignal.net.Network
import org.signal.libsignal.zkgroup.receipts.ClientZkReceiptOperations
import org.pirtch.network.api.AccountApiV2
import org.pirtch.network.api.ArchiveApiV2
import org.pirtch.network.api.AttachmentApi
import org.pirtch.network.api.CallingApi
import org.pirtch.network.api.CdnApi
import org.pirtch.network.api.CdsApi
import org.pirtch.network.api.CertificateApi
import org.pirtch.network.api.KeysApiV2
import org.pirtch.network.api.LinkDeviceApi
import org.pirtch.network.api.MessageApiV2
import org.pirtch.network.api.PaymentsApi
import org.pirtch.network.api.ProfileApi
import org.pirtch.network.api.ProvisioningApi
import org.pirtch.network.api.RateLimitChallengeApi
import org.pirtch.network.api.RegistrationApiV2
import org.pirtch.network.api.RemoteConfigApi
import org.pirtch.network.api.SvrBApi
import org.pirtch.network.api.UsernameApi
import org.pirtch.network.config.NetworkProxyState
import org.pirtch.network.config.TrustStore
import org.pirtch.network.rest.PirtchRestClient
import org.pirtch.network.service.ArchiveService
import org.pirtch.network.service.CdnService
import org.pirtch.network.service.MessageService
import org.pirtch.network.service.StorageServiceService
import org.pirtch.network.service.TwoFactorMethodService
import org.pirtch.network.service.UsernameService
import org.pirtch.network.util.Tls12SocketFactory
import org.pirtch.network.util.TlsProxySocketFactory
import org.thoughtcrime.securesms.crypto.storage.PirtchServiceDataStoreImpl
import org.thoughtcrime.securesms.groups.GroupsV2Authorization
import org.thoughtcrime.securesms.groups.GroupsV2AuthorizationMemoryValueCache
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.messages.IncomingMessageObserver
import org.thoughtcrime.securesms.payments.Payments
import org.thoughtcrime.securesms.push.PirtchServiceNetworkAccess
import org.thoughtcrime.securesms.push.PirtchServiceTrustStore
import org.whispersystems.pirtchservice.api.PirtchServiceAccountManager
import org.whispersystems.pirtchservice.api.PirtchServiceMessageReceiver
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender
import org.whispersystems.pirtchservice.api.account.AccountApi
import org.whispersystems.pirtchservice.api.donations.DonationsApi
import org.whispersystems.pirtchservice.api.groupsv2.GroupsV2Operations
import org.whispersystems.pirtchservice.api.keys.KeysApi
import org.whispersystems.pirtchservice.api.message.MessageApi
import org.whispersystems.pirtchservice.api.registration.RegistrationApi
import org.whispersystems.pirtchservice.api.services.DonationsService
import org.whispersystems.pirtchservice.api.services.ProfileService
import org.whispersystems.pirtchservice.api.storage.StorageServiceApi
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.api.websocket.WebSocketUnavailableException
import org.whispersystems.pirtchservice.internal.push.PushServiceSocket
import org.whispersystems.pirtchservice.internal.util.BlacklistingTrustManager
import org.whispersystems.pirtchservice.internal.util.Util
import java.security.KeyManagementException
import java.security.NoSuchAlgorithmException
import java.util.function.Supplier
import javax.net.ssl.SSLContext
import javax.net.ssl.X509TrustManager

/**
 * A subset of [AppDependencies] that relies on the network. We bundle them together because when the network
 * needs to get reset, we just throw out the whole thing and recreate it.
 */
class NetworkDependenciesModule(
  private val application: Application,
  private val provider: AppDependencies.Provider,
  private val authWebSocket: PirtchWebSocket.AuthenticatedWebSocket,
  private val unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket,
  private val libsignalNetworkSupplier: Supplier<Network>
) {

  companion object {
    private val TAG = "NetworkDependencies"
  }

  val pirtchServiceNetworkAccess: PirtchServiceNetworkAccess by lazy {
    provider.providePirtchServiceNetworkAccess()
  }

  private val _protocolStore = resettableLazy {
    provider.provideProtocolStore()
  }
  val protocolStore: PirtchServiceDataStoreImpl by _protocolStore

  private val _pirtchServiceMessageSender = resettableLazy {
    provider.providePirtchServiceMessageSender(protocolStore, pushServiceSocket, messageApi, keysApi, cdnService)
  }
  val pirtchServiceMessageSender: PirtchServiceMessageSender by _pirtchServiceMessageSender

  val messageApiV2: MessageApiV2 by lazy { provider.provideMessageApiV2(authWebSocket, unauthWebSocket) }

  val keysApiV2: KeysApiV2 by lazy { provider.provideKeysApiV2(authWebSocket, unauthWebSocket) }

  val messageService: MessageService by lazy { provider.provideMessageService(protocolStore, messageApiV2, keysApiV2) }

  val incomingMessageObserver: IncomingMessageObserver by lazy {
    provider.provideIncomingMessageObserver(authWebSocket, unauthWebSocket)
  }

  val pushServiceSocket: PushServiceSocket by lazy {
    provider.providePushServiceSocket(pirtchServiceNetworkAccess.getConfiguration(), pirtchServiceNetworkAccess.uncensoredConfiguration, ::preferDirectRoute, groupsV2Operations)
  }

  private val _pirtchRestClient = lazy {
    provider.providePirtchRestClient(pirtchServiceNetworkAccess.getConfiguration(), pirtchServiceNetworkAccess.uncensoredConfiguration, ::preferDirectRoute)
  }
  val pirtchRestClient: PirtchRestClient by _pirtchRestClient

  /**
   * Whether CDN and storage requests should go direct even with censorship circumvention enabled. A direct chat connection
   * is a strong hint that the other services are reachable directly too, unless a direct request recently failed.
   */
  private fun preferDirectRoute(): Boolean {
    return (authWebSocket.isConnectedDirectly || unauthWebSocket.isConnectedDirectly) &&
      !pirtchServiceNetworkAccess.hasRecentDirectTransportFailure()
  }

  val pirtchServiceAccountManager: PirtchServiceAccountManager by lazy {
    provider.providePirtchServiceAccountManager(authWebSocket, accountApi, pushServiceSocket, cdnService, groupsV2Operations)
  }

  val networkProxyState: NetworkProxyState = NetworkProxyState()

  val groupsV2Authorization: GroupsV2Authorization by lazy {
    val authCache: GroupsV2Authorization.ValueCache = GroupsV2AuthorizationMemoryValueCache(PirtchStore.groupsV2AciAuthorizationCache)
    GroupsV2Authorization(pirtchServiceAccountManager.groupsV2Api, authCache)
  }

  val groupsV2Operations: GroupsV2Operations by lazy {
    provider.provideGroupsV2Operations(pirtchServiceNetworkAccess.getConfiguration())
  }

  val clientZkReceiptOperations: ClientZkReceiptOperations by lazy {
    provider.provideClientZkReceiptOperations(pirtchServiceNetworkAccess.getConfiguration())
  }

  val pirtchServiceMessageReceiver: PirtchServiceMessageReceiver by lazy {
    provider.providePirtchServiceMessageReceiver(pushServiceSocket)
  }

  val payments: Payments by lazy {
    provider.providePayments(paymentsApi)
  }

  val profileService: ProfileService by lazy {
    provider.provideProfileService(groupsV2Operations.profileOperations, authWebSocket, unauthWebSocket)
  }

  val donationsService: DonationsService by lazy {
    provider.provideDonationsService(donationsApi)
  }

  val archiveApiV2: ArchiveApiV2 by lazy { provider.provideArchiveApiV2(authWebSocket, unauthWebSocket, pirtchServiceNetworkAccess.getConfiguration()) }

  val archiveService: ArchiveService by lazy { provider.provideArchiveService(archiveApiV2) }

  val keysApi: KeysApi by lazy {
    provider.provideKeysApi(authWebSocket, unauthWebSocket)
  }

  val attachmentApi: AttachmentApi by lazy {
    provider.provideAttachmentApi(authWebSocket)
  }

  val cdnApi: CdnApi by lazy { provider.provideCdnApi(pirtchRestClient) }

  val cdnService: CdnService by lazy { provider.provideCdnService(cdnApi, attachmentApi) }

  val linkDeviceApi: LinkDeviceApi by lazy {
    provider.provideLinkDeviceApi(authWebSocket)
  }

  val registrationApi: RegistrationApi by lazy {
    provider.provideRegistrationApi(pushServiceSocket)
  }

  val registrationApiV2: RegistrationApiV2 by lazy { provider.provideRegistrationApiV2(pirtchRestClient) }

  val storageServiceApi: StorageServiceApi by lazy {
    provider.provideStorageServiceApi(authWebSocket, pushServiceSocket)
  }

  val storageService: StorageServiceService by lazy { provider.provideStorageService(storageServiceApi) }

  val accountApi: AccountApi by lazy {
    provider.provideAccountApi(authWebSocket)
  }

  val accountApiV2: AccountApiV2 by lazy {
    provider.provideAccountApiV2(authWebSocket)
  }

  val usernameService: UsernameService by lazy { provider.provideUsernameService(accountApiV2) }

  val twoFactorMethodService: TwoFactorMethodService by lazy { provider.provideTwoFactorMethodService(accountApiV2) }

  val usernameApi: UsernameApi by lazy {
    provider.provideUsernameApi(unauthWebSocket)
  }

  val callingApi: CallingApi by lazy {
    provider.provideCallingApi(authWebSocket, unauthWebSocket, pushServiceSocket)
  }

  val paymentsApi: PaymentsApi by lazy {
    provider.providePaymentsApi(authWebSocket)
  }

  val cdsApi: CdsApi by lazy {
    provider.provideCdsApi(authWebSocket)
  }

  val rateLimitChallengeApi: RateLimitChallengeApi by lazy {
    provider.provideRateLimitChallengeApi(authWebSocket)
  }

  val messageApi: MessageApi by lazy {
    provider.provideMessageApi(authWebSocket, unauthWebSocket)
  }

  val provisioningApi: ProvisioningApi by lazy {
    provider.provideProvisioningApi(authWebSocket, unauthWebSocket)
  }

  val certificateApi: CertificateApi by lazy {
    provider.provideCertificateApi(authWebSocket)
  }

  val profileApi: ProfileApi by lazy {
    provider.provideProfileApi(authWebSocket, unauthWebSocket, cdnApi, groupsV2Operations.profileOperations)
  }

  val remoteConfigApi: RemoteConfigApi by lazy {
    provider.provideRemoteConfigApi(authWebSocket)
  }

  val donationsApi: DonationsApi by lazy {
    provider.provideDonationsApi(authWebSocket, unauthWebSocket)
  }

  val svrBApi: SvrBApi by lazy {
    provider.provideSvrBApi(libsignalNetworkSupplier.get())
  }

  val keyTransparencyApi: KeyTransparencyApi by lazy {
    provider.provideKeyTransparencyApi(unauthWebSocket)
  }

  val okHttpClient: OkHttpClient by lazy {
    provider.provideOkHttpClient()
  }

  val pirtchOkHttpClient: OkHttpClient by lazy {
    try {
      val baseClient = okHttpClient
      val sslContext = SSLContext.getInstance("TLS")
      val trustStore: TrustStore = PirtchServiceTrustStore(application)
      val trustManagers = BlacklistingTrustManager.createFor(trustStore)

      sslContext.init(null, trustManagers, null)

      val builder = baseClient.newBuilder()
        .sslSocketFactory(Tls12SocketFactory(sslContext.socketFactory), trustManagers[0] as X509TrustManager)
        .connectionSpecs(Util.immutableList(ConnectionSpec.RESTRICTED_TLS))

      val proxy = pirtchServiceNetworkAccess.getConfiguration().pirtchProxy.orNull()
      if (proxy != null) {
        builder.socketFactory(TlsProxySocketFactory(proxy.host, proxy.port, pirtchServiceNetworkAccess.getConfiguration().dns))
      }

      builder.build()
    } catch (e: NoSuchAlgorithmException) {
      throw AssertionError(e)
    } catch (e: KeyManagementException) {
      throw AssertionError(e)
    }
  }

  fun closeConnections() {
    Log.i(TAG, "Closing connections.")
    incomingMessageObserver.terminate()
    if (_pirtchServiceMessageSender.isInitialized()) {
      pirtchServiceMessageSender.cancelInFlightRequests()
    }
    if (_pirtchRestClient.isInitialized()) {
      pirtchRestClient.cancelInFlightRequests()
    }
    unauthWebSocket.disconnect()
  }

  fun openConnections() {
    try {
      authWebSocket.connect()
    } catch (e: WebSocketUnavailableException) {
      Log.w(TAG, "Not allowed to start auth websocket", e)
    }

    try {
      unauthWebSocket.connect()
    } catch (e: WebSocketUnavailableException) {
      Log.w(TAG, "Not allowed to start unauth websocket", e)
    }

    incomingMessageObserver
  }

  fun resetProtocolStores() {
    _protocolStore.reset()
    _pirtchServiceMessageSender.reset()
  }
}
