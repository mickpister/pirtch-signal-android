package org.thoughtcrime.securesms.dependencies

import androidx.media3.exoplayer.ExoPlayer
import io.mockk.every
import io.mockk.mockk
import okhttp3.OkHttpClient
import org.pirtch.core.util.billing.BillingApi
import org.pirtch.core.util.concurrent.DeadlockDetector
import org.pirtch.core.util.contentproviders.BlobProvider
import org.pirtch.donations.permits.DonationPermitsRepository
import org.signal.libsignal.net.Network
import org.signal.libsignal.zkgroup.profiles.ClientZkProfileOperations
import org.signal.libsignal.zkgroup.receipts.ClientZkReceiptOperations
import org.pirtch.locale.LanguageSplitRepository
import org.pirtch.network.api.AccountApiV2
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
import org.pirtch.network.config.PirtchServiceConfiguration
import org.pirtch.network.rest.PirtchRestClient
import org.pirtch.network.service.CdnService
import org.pirtch.network.service.MessageService
import org.pirtch.network.service.StorageServiceService
import org.pirtch.network.service.TwoFactorMethodService
import org.pirtch.network.service.UsernameService
import org.pirtch.video.exo.ExoPlayerPool
import org.thoughtcrime.securesms.components.TypingStatusRepository
import org.thoughtcrime.securesms.components.TypingStatusSender
import org.thoughtcrime.securesms.crypto.storage.PirtchServiceDataStoreImpl
import org.thoughtcrime.securesms.database.DatabaseObserver
import org.thoughtcrime.securesms.database.PendingRetryReceiptCache
import org.thoughtcrime.securesms.jobmanager.JobManager
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.megaphone.MegaphoneRepository
import org.thoughtcrime.securesms.messages.IncomingMessageObserver
import org.thoughtcrime.securesms.notifications.MessageNotifier
import org.thoughtcrime.securesms.payments.Payments
import org.thoughtcrime.securesms.push.PirtchServiceNetworkAccess
import org.thoughtcrime.securesms.recipients.LiveRecipientCache
import org.thoughtcrime.securesms.revealable.ViewOnceMessageManager
import org.thoughtcrime.securesms.service.DeletedCallEventManager
import org.thoughtcrime.securesms.service.ExpiringArchivedStoriesManager
import org.thoughtcrime.securesms.service.ExpiringMessageManager
import org.thoughtcrime.securesms.service.ExpiringStoriesManager
import org.thoughtcrime.securesms.service.PendingRetryReceiptManager
import org.thoughtcrime.securesms.service.PinnedMessageManager
import org.thoughtcrime.securesms.service.ScheduledMessageManager
import org.thoughtcrime.securesms.service.TrimThreadsByDateManager
import org.thoughtcrime.securesms.service.UnreadReminderManager
import org.thoughtcrime.securesms.service.webrtc.PirtchCallManager
import org.thoughtcrime.securesms.shakereport.ShakeToReport
import org.thoughtcrime.securesms.util.EarlyMessageCache
import org.thoughtcrime.securesms.util.FrameRateTracker
import org.thoughtcrime.securesms.video.exo.GiphyMp4Cache
import org.thoughtcrime.securesms.webrtc.audio.AudioManagerCompat
import org.whispersystems.pirtchservice.api.PirtchServiceAccountManager
import org.whispersystems.pirtchservice.api.PirtchServiceDataStore
import org.whispersystems.pirtchservice.api.PirtchServiceMessageReceiver
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender
import org.whispersystems.pirtchservice.api.account.AccountApi
import org.whispersystems.pirtchservice.api.donations.DonationsApi
import org.whispersystems.pirtchservice.api.groupsv2.GroupAvatarUploader
import org.whispersystems.pirtchservice.api.groupsv2.GroupsV2Operations
import org.whispersystems.pirtchservice.api.keys.KeysApi
import org.whispersystems.pirtchservice.api.message.MessageApi
import org.whispersystems.pirtchservice.api.messages.AttachmentUploader
import org.whispersystems.pirtchservice.api.registration.RegistrationApi
import org.whispersystems.pirtchservice.api.services.DonationsService
import org.whispersystems.pirtchservice.api.services.ProfileService
import org.whispersystems.pirtchservice.api.storage.StorageServiceApi
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket
import org.whispersystems.pirtchservice.internal.push.PushServiceSocket
import java.util.function.BooleanSupplier
import java.util.function.Supplier

class MockApplicationDependencyProvider : AppDependencies.Provider {
  override fun providePushServiceSocket(pirtchServiceConfiguration: PirtchServiceConfiguration, uncensoredConfiguration: PirtchServiceConfiguration, preferDirectRoute: BooleanSupplier, groupsV2Operations: GroupsV2Operations): PushServiceSocket {
    return mockk(relaxed = true)
  }

  override fun providePirtchRestClient(pirtchServiceConfiguration: PirtchServiceConfiguration, uncensoredConfiguration: PirtchServiceConfiguration, preferDirectRoute: BooleanSupplier): PirtchRestClient {
    return mockk(relaxed = true)
  }

  override fun provideOkHttpClient(): OkHttpClient {
    return mockk(relaxed = true)
  }

  override fun provideGroupsV2Operations(pirtchServiceConfiguration: PirtchServiceConfiguration): GroupsV2Operations {
    return mockk(relaxed = true)
  }

  override fun providePirtchServiceAccountManager(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, accountApi: AccountApi, pushServiceSocket: PushServiceSocket, groupAvatarUploader: GroupAvatarUploader, groupsV2Operations: GroupsV2Operations): PirtchServiceAccountManager {
    return mockk(relaxed = true)
  }

  override fun providePirtchServiceMessageSender(
    protocolStore: PirtchServiceDataStore,
    pushServiceSocket: PushServiceSocket,
    messageApi: MessageApi,
    keysApi: KeysApi,
    attachmentUploader: AttachmentUploader
  ): PirtchServiceMessageSender {
    return mockk(relaxed = true)
  }

  override fun provideArchiveApiV2(
    authWebSocket: PirtchWebSocket.AuthenticatedWebSocket,
    unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket,
    pirtchServiceConfiguration: PirtchServiceConfiguration
  ): org.pirtch.network.api.ArchiveApiV2 {
    return mockk(relaxed = true)
  }

  override fun provideArchiveService(archiveApi: org.pirtch.network.api.ArchiveApiV2): org.pirtch.network.service.ArchiveService {
    return mockk(relaxed = true)
  }

  override fun provideStorageService(storageServiceApi: StorageServiceApi): StorageServiceService {
    return mockk(relaxed = true)
  }

  override fun provideMessageService(
    protocolStore: PirtchServiceDataStore,
    messageApiV2: MessageApiV2,
    keysApiV2: KeysApiV2
  ): MessageService {
    return mockk(relaxed = true)
  }

  override fun providePirtchServiceMessageReceiver(pushServiceSocket: PushServiceSocket): PirtchServiceMessageReceiver {
    return mockk(relaxed = true)
  }

  override fun providePirtchServiceNetworkAccess(): PirtchServiceNetworkAccess {
    return mockk(relaxed = true)
  }

  override fun provideRecipientCache(): LiveRecipientCache {
    return mockk(relaxed = true)
  }

  override fun provideJobManager(configurationBuilder: JobManager.Configuration.Builder): JobManager {
    return mockk(relaxed = true)
  }

  override fun provideJobManagerConfigurationBuilder(): JobManager.Configuration.Builder {
    return mockk(relaxed = true)
  }

  override fun provideFrameRateTracker(): FrameRateTracker {
    return mockk(relaxed = true)
  }

  override fun provideMegaphoneRepository(): MegaphoneRepository {
    return mockk(relaxed = true)
  }

  override fun provideEarlyMessageCache(): EarlyMessageCache {
    return mockk(relaxed = true)
  }

  override fun provideMessageNotifier(): MessageNotifier {
    return mockk(relaxed = true)
  }

  override fun provideIncomingMessageObserver(webSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): IncomingMessageObserver {
    return mockk(relaxed = true)
  }

  override fun provideTrimThreadsByDateManager(): TrimThreadsByDateManager {
    return mockk(relaxed = true)
  }

  override fun provideViewOnceMessageManager(): ViewOnceMessageManager {
    return mockk(relaxed = true)
  }

  override fun provideExpiringStoriesManager(): ExpiringStoriesManager {
    return mockk(relaxed = true)
  }

  override fun provideExpiringArchivedStoriesManager(): ExpiringArchivedStoriesManager {
    return mockk(relaxed = true)
  }

  override fun provideExpiringMessageManager(): ExpiringMessageManager {
    return mockk(relaxed = true)
  }

  override fun provideDeletedCallEventManager(): DeletedCallEventManager {
    return mockk(relaxed = true)
  }

  override fun provideTypingStatusRepository(): TypingStatusRepository {
    return mockk(relaxed = true)
  }

  override fun provideTypingStatusSender(): TypingStatusSender {
    return mockk(relaxed = true)
  }

  override fun provideDatabaseObserver(): DatabaseObserver {
    return mockk(relaxed = true)
  }

  override fun providePayments(paymentsApi: PaymentsApi): Payments {
    return mockk(relaxed = true)
  }

  override fun provideShakeToReport(): ShakeToReport {
    return mockk(relaxed = true)
  }

  override fun providePirtchCallManager(): PirtchCallManager {
    return mockk(relaxed = true)
  }

  override fun providePendingRetryReceiptManager(): PendingRetryReceiptManager {
    return mockk(relaxed = true)
  }

  override fun providePendingRetryReceiptCache(): PendingRetryReceiptCache {
    return mockk(relaxed = true)
  }

  override fun provideProtocolStore(): PirtchServiceDataStoreImpl {
    return mockk(relaxed = true) {
      every { pniOrNull() } answers { if (PirtchStore.account.pni != null) pni() else null }
    }
  }

  override fun provideGiphyMp4Cache(): GiphyMp4Cache {
    return mockk(relaxed = true)
  }

  override fun provideExoPlayerPool(): ExoPlayerPool<ExoPlayer> {
    return mockk(relaxed = true)
  }

  override fun provideAndroidCallAudioManager(): AudioManagerCompat {
    return mockk(relaxed = true)
  }

  override fun provideDonationsService(donationsApi: DonationsApi): DonationsService {
    return mockk(relaxed = true)
  }

  override fun provideDonationPermitsRepository(zkGroupServerPublicParams: ByteArray): DonationPermitsRepository {
    return mockk(relaxed = true)
  }

  override fun provideProfileService(
    profileOperations: ClientZkProfileOperations,
    authWebSocket: PirtchWebSocket.AuthenticatedWebSocket,
    unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket
  ): ProfileService {
    return mockk(relaxed = true)
  }

  override fun provideDeadlockDetector(): DeadlockDetector {
    return mockk(relaxed = true)
  }

  override fun provideClientZkReceiptOperations(pirtchServiceConfiguration: PirtchServiceConfiguration): ClientZkReceiptOperations {
    return mockk(relaxed = true)
  }

  override fun provideScheduledMessageManager(): ScheduledMessageManager {
    return mockk(relaxed = true)
  }

  override fun providePinnedMessageManager(): PinnedMessageManager {
    return mockk(relaxed = true)
  }

  override fun provideLanguageSplitRepository(): LanguageSplitRepository {
    return mockk(relaxed = true)
  }

  override fun provideUnreadReminderManager(): UnreadReminderManager {
    return mockk(relaxed = true)
  }

  override fun provideLibsignalNetwork(config: PirtchServiceConfiguration, proxyState: NetworkProxyState): Network {
    return mockk(relaxed = true)
  }

  override fun provideBillingApi(): BillingApi {
    return mockk(relaxed = true)
  }

  override fun provideCdnService(cdnApi: CdnApi, attachmentApi: AttachmentApi): CdnService {
    return mockk(relaxed = true)
  }

  override fun provideKeysApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): KeysApi {
    return mockk(relaxed = true)
  }

  override fun provideKeysApiV2(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): KeysApiV2 {
    return mockk(relaxed = true)
  }

  override fun provideMessageApiV2(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): MessageApiV2 {
    return mockk(relaxed = true)
  }

  override fun provideAttachmentApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): AttachmentApi {
    return mockk(relaxed = true)
  }

  override fun provideCdnApi(pirtchRestClient: PirtchRestClient): CdnApi {
    return mockk(relaxed = true)
  }

  override fun provideLinkDeviceApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): LinkDeviceApi {
    return mockk(relaxed = true)
  }

  override fun provideRegistrationApi(pushServiceSocket: PushServiceSocket): RegistrationApi {
    return mockk(relaxed = true)
  }

  override fun provideRegistrationApiV2(pirtchRestClient: PirtchRestClient): RegistrationApiV2 {
    return mockk(relaxed = true)
  }

  override fun provideStorageServiceApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, pushServiceSocket: PushServiceSocket): StorageServiceApi {
    return mockk(relaxed = true)
  }

  override fun provideAuthWebSocket(pirtchServiceConfigurationSupplier: Supplier<PirtchServiceConfiguration>, libSignalNetworkSupplier: Supplier<Network>): PirtchWebSocket.AuthenticatedWebSocket {
    return mockk(relaxed = true)
  }

  override fun provideUnauthWebSocket(pirtchServiceConfigurationSupplier: Supplier<PirtchServiceConfiguration>, libSignalNetworkSupplier: Supplier<Network>): PirtchWebSocket.UnauthenticatedWebSocket {
    return mockk(relaxed = true)
  }

  override fun provideAccountApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): AccountApi {
    return mockk(relaxed = true)
  }

  override fun provideAccountApiV2(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): AccountApiV2 {
    return mockk(relaxed = true)
  }

  override fun provideUsernameService(accountApi: AccountApiV2): UsernameService {
    return mockk(relaxed = true)
  }

  override fun provideTwoFactorMethodService(accountApi: AccountApiV2): TwoFactorMethodService {
    return mockk(relaxed = true)
  }

  override fun provideUsernameApi(unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): UsernameApi {
    return mockk(relaxed = true)
  }

  override fun provideCallingApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket, pushServiceSocket: PushServiceSocket): CallingApi {
    return mockk(relaxed = true)
  }

  override fun providePaymentsApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): PaymentsApi {
    return mockk(relaxed = true)
  }

  override fun provideCdsApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): CdsApi {
    return mockk(relaxed = true)
  }

  override fun provideRateLimitChallengeApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): RateLimitChallengeApi {
    return mockk(relaxed = true)
  }

  override fun provideMessageApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): MessageApi {
    return mockk(relaxed = true)
  }

  override fun provideProvisioningApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): ProvisioningApi {
    return mockk(relaxed = true)
  }

  override fun provideCertificateApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): CertificateApi {
    return mockk(relaxed = true)
  }

  override fun provideProfileApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket, cdnApi: CdnApi, clientZkProfileOperations: ClientZkProfileOperations): ProfileApi {
    return mockk(relaxed = true)
  }

  override fun provideRemoteConfigApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket): RemoteConfigApi {
    return mockk(relaxed = true)
  }

  override fun provideDonationsApi(authWebSocket: PirtchWebSocket.AuthenticatedWebSocket, unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): DonationsApi {
    return mockk(relaxed = true)
  }

  override fun provideSvrBApi(libSignalNetwork: Network): SvrBApi {
    return mockk(relaxed = true)
  }

  override fun provideKeyTransparencyApi(unauthWebSocket: PirtchWebSocket.UnauthenticatedWebSocket): KeyTransparencyApi {
    return mockk(relaxed = true)
  }

  override fun provideBlobs(): BlobProvider {
    return mockk(relaxed = true)
  }
}
