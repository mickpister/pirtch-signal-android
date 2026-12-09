package org.thoughtcrime.securesms.dependencies;

import android.annotation.SuppressLint;
import android.app.Application;
import android.os.Handler;
import android.os.HandlerThread;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;
import androidx.media3.exoplayer.ExoPlayer;

import org.jetbrains.annotations.NotNull;
import org.pirtch.billing.BillingFactory;
import org.pirtch.core.models.ServiceId.ACI;
import org.pirtch.core.models.ServiceId.PNI;
import org.pirtch.core.util.AppForegroundObserver;
import org.pirtch.core.util.ByteUnit;
import org.pirtch.core.util.SleepTimer;
import org.pirtch.core.util.ThreadUtil;
import org.pirtch.core.util.billing.BillingApi;
import org.pirtch.core.util.concurrent.DeadlockDetector;
import org.pirtch.core.util.concurrent.PirtchExecutors;
import org.pirtch.core.util.contentproviders.BlobProvider;
import org.pirtch.donations.permits.DonationPermitsRepository;
import org.signal.libsignal.net.Network;
import org.signal.libsignal.protocol.SignalProtocolAddress;
import org.signal.libsignal.zkgroup.GenericServerPublicParams;
import org.signal.libsignal.zkgroup.InvalidInputException;
import org.signal.libsignal.zkgroup.ServerPublicParams;
import org.signal.libsignal.zkgroup.profiles.ClientZkProfileOperations;
import org.signal.libsignal.zkgroup.receipts.ClientZkReceiptOperations;
import org.pirtch.locale.LanguageSplitRepository;
import org.pirtch.network.api.AccountApiV2;
import org.pirtch.network.api.ArchiveApiV2;
import org.pirtch.network.api.AttachmentApi;
import org.pirtch.network.api.CallingApi;
import org.pirtch.network.api.CdnApi;
import org.pirtch.network.api.CdsApi;
import org.pirtch.network.api.CertificateApi;
import org.pirtch.network.api.KeysApiV2;
import org.pirtch.network.api.LinkDeviceApi;
import org.pirtch.network.api.MessageApiV2;
import org.pirtch.network.api.PaymentsApi;
import org.pirtch.network.api.ProfileApi;
import org.pirtch.network.api.ProvisioningApi;
import org.pirtch.network.api.RateLimitChallengeApi;
import org.pirtch.network.api.RegistrationApiV2;
import org.pirtch.network.api.RemoteConfigApi;
import org.pirtch.network.api.SvrBApi;
import org.pirtch.network.api.UsernameApi;
import org.pirtch.network.config.LibSignalNetworkExtensions;
import org.pirtch.network.config.NetworkProxyState;
import org.pirtch.network.config.ProxyConfig;
import org.pirtch.network.config.PirtchServiceConfiguration;
import org.pirtch.network.rest.PirtchRestClient;
import org.pirtch.network.util.Tls12SocketFactory;
import org.pirtch.network.service.ArchiveService;
import org.pirtch.network.service.CdnService;
import org.pirtch.network.service.GroupMessageService;
import org.pirtch.network.service.IndividualMessageService;
import org.pirtch.network.service.MessageService;
import org.pirtch.network.service.StorageServiceService;
import org.pirtch.network.service.TwoFactorMethodService;
import org.pirtch.network.service.UsernameService;
import org.pirtch.remoteconfig.RemoteConfig;
import org.pirtch.video.exo.ExoPlayerPool;
import org.thoughtcrime.securesms.BuildConfig;
import org.thoughtcrime.securesms.backup.v2.PirtchStoreArchiveCacheStore;
import org.thoughtcrime.securesms.components.TypingStatusRepository;
import org.thoughtcrime.securesms.components.TypingStatusSender;
import org.thoughtcrime.securesms.components.settings.app.subscription.permits.DonationPermits;
import org.thoughtcrime.securesms.components.settings.app.subscription.permits.NetworkDonationPermitIssuer;
import org.thoughtcrime.securesms.crypto.AppAttachmentSecretStore;
import org.thoughtcrime.securesms.crypto.ReentrantSessionLock;
import org.thoughtcrime.securesms.crypto.storage.PirtchBaseIdentityKeyStore;
import org.thoughtcrime.securesms.crypto.storage.PirtchIdentityKeyStore;
import org.thoughtcrime.securesms.crypto.storage.PirtchKyberPreKeyStore;
import org.thoughtcrime.securesms.crypto.storage.PirtchSenderKeyStore;
import org.thoughtcrime.securesms.crypto.storage.PirtchServiceAccountDataStoreImpl;
import org.thoughtcrime.securesms.crypto.storage.PirtchServiceDataStoreImpl;
import org.thoughtcrime.securesms.crypto.storage.TextSecurePreKeyStore;
import org.thoughtcrime.securesms.crypto.storage.TextSecureSessionStore;
import org.thoughtcrime.securesms.database.DatabaseObserver;
import org.thoughtcrime.securesms.database.JobDatabase;
import org.thoughtcrime.securesms.database.PendingRetryReceiptCache;
import org.thoughtcrime.securesms.jobmanager.JobManager;
import org.thoughtcrime.securesms.jobmanager.JobMigrator;
import org.thoughtcrime.securesms.jobmanager.impl.FactoryJobPredicate;
import org.thoughtcrime.securesms.jobs.AttachmentCompressionJob;
import org.thoughtcrime.securesms.jobs.AttachmentUploadJob;
import org.thoughtcrime.securesms.jobs.FastJobStorage;
import org.thoughtcrime.securesms.jobs.GroupCallUpdateSendJob;
import org.thoughtcrime.securesms.jobs.IndividualSendJob;
import org.thoughtcrime.securesms.jobs.IndividualSendJobV2;
import org.thoughtcrime.securesms.jobs.JobManagerFactories;
import org.thoughtcrime.securesms.jobs.MarkerJob;
import org.thoughtcrime.securesms.jobs.PreKeysSyncJob;
import org.thoughtcrime.securesms.jobs.PushGroupSendJob;
import org.thoughtcrime.securesms.jobs.PushProcessMessageJob;
import org.thoughtcrime.securesms.jobs.ReactionSendJob;
import org.thoughtcrime.securesms.jobs.SendDeliveryReceiptJob;
import org.thoughtcrime.securesms.jobs.TypingSendJob;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.megaphone.MegaphoneRepository;
import org.thoughtcrime.securesms.messages.AppMessageSendDependencies;
import org.thoughtcrime.securesms.messages.IncomingMessageObserver;
import org.thoughtcrime.securesms.net.DeviceTransferBlockingInterceptor;
import org.thoughtcrime.securesms.net.PirtchWebSocketHealthMonitor;
import org.thoughtcrime.securesms.net.StandardUserAgentInterceptor;
import org.thoughtcrime.securesms.notifications.MessageNotifier;
import org.thoughtcrime.securesms.notifications.OptimizedMessageNotifier;
import org.thoughtcrime.securesms.payments.MobileCoinConfig;
import org.thoughtcrime.securesms.payments.Payments;
import org.thoughtcrime.securesms.push.SecurityEventListener;
import org.thoughtcrime.securesms.push.PirtchServiceNetworkAccess;
import org.thoughtcrime.securesms.recipients.LiveRecipientCache;
import org.thoughtcrime.securesms.revealable.ViewOnceMessageManager;
import org.thoughtcrime.securesms.service.DeletedCallEventManager;
import org.thoughtcrime.securesms.service.ExpiringArchivedStoriesManager;
import org.thoughtcrime.securesms.service.ExpiringMessageManager;
import org.thoughtcrime.securesms.service.ExpiringStoriesManager;
import org.thoughtcrime.securesms.service.PendingRetryReceiptManager;
import org.thoughtcrime.securesms.service.PinnedMessageManager;
import org.thoughtcrime.securesms.service.ScheduledMessageManager;
import org.thoughtcrime.securesms.service.TrimThreadsByDateManager;
import org.thoughtcrime.securesms.service.UnreadReminderManager;
import org.thoughtcrime.securesms.service.webrtc.PirtchCallManager;
import org.thoughtcrime.securesms.shakereport.ShakeToReport;
import org.thoughtcrime.securesms.stories.Stories;
import org.thoughtcrime.securesms.util.AdaptiveSleepTimer;
import org.thoughtcrime.securesms.util.EarlyMessageCache;
import org.thoughtcrime.securesms.util.Environment;
import org.thoughtcrime.securesms.util.FrameRateTracker;
import org.thoughtcrime.securesms.util.PreKeyBatcher;
import org.thoughtcrime.securesms.video.exo.GiphyMp4Cache;
import org.thoughtcrime.securesms.video.exo.SimpleExoPlayerPool;
import org.thoughtcrime.securesms.webrtc.audio.AudioManagerCompat;
import org.whispersystems.pirtchservice.api.PirtchServiceAccountDataStore;
import org.whispersystems.pirtchservice.api.PirtchServiceAccountManager;
import org.whispersystems.pirtchservice.api.PirtchServiceDataStore;
import org.whispersystems.pirtchservice.api.PirtchServiceMessageReceiver;
import org.whispersystems.pirtchservice.api.PirtchServiceMessageSender;
import org.whispersystems.pirtchservice.api.account.AccountApi;
import org.whispersystems.pirtchservice.api.crypto.PirtchServiceCipher;
import org.whispersystems.pirtchservice.api.donations.DonationsApi;
import org.whispersystems.pirtchservice.api.groupsv2.ClientZkOperations;
import org.whispersystems.pirtchservice.api.groupsv2.GroupAvatarUploader;
import org.whispersystems.pirtchservice.api.groupsv2.GroupsV2Operations;
import org.whispersystems.pirtchservice.api.keys.KeysApi;
import org.whispersystems.pirtchservice.api.keys.PreKeyRepository;
import org.whispersystems.pirtchservice.api.message.MessageApi;
import org.whispersystems.pirtchservice.api.messages.AttachmentUploader;
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress;
import org.whispersystems.pirtchservice.api.registration.RegistrationApi;
import org.whispersystems.pirtchservice.api.services.DonationsService;
import org.whispersystems.pirtchservice.api.services.ProfileService;
import org.whispersystems.pirtchservice.api.storage.StorageServiceApi;
import org.whispersystems.pirtchservice.api.util.CredentialsProvider;
import org.whispersystems.pirtchservice.api.websocket.PirtchWebSocket;
import org.whispersystems.pirtchservice.api.websocket.WebSocketFactory;
import org.whispersystems.pirtchservice.api.websocket.WebSocketUnavailableException;
import org.whispersystems.pirtchservice.internal.push.PushServiceSocket;
import org.whispersystems.pirtchservice.internal.util.BlacklistingTrustManager;
import org.whispersystems.pirtchservice.internal.websocket.LibSignalChatConnection;

import java.security.KeyManagementException;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import okhttp3.OkHttpClient;

/**
 * Implementation of {@link AppDependencies.Provider} that provides real app dependencies.
 */
public class ApplicationDependencyProvider implements AppDependencies.Provider {

  private final Application context;

  public ApplicationDependencyProvider(@NonNull Application context) {
    this.context = context;
  }

  private @NonNull ClientZkOperations provideClientZkOperations(@NonNull PirtchServiceConfiguration pirtchServiceConfiguration) {
    return ClientZkOperations.create(pirtchServiceConfiguration);
  }

  @Override
  public @NonNull PushServiceSocket providePushServiceSocket(@NonNull PirtchServiceConfiguration pirtchServiceConfiguration,
                                                             @NonNull PirtchServiceConfiguration uncensoredConfiguration,
                                                             @NonNull BooleanSupplier preferDirectRoute,
                                                             @NonNull GroupsV2Operations groupsV2Operations) {
    return new PushServiceSocket(pirtchServiceConfiguration,
                                 uncensoredConfiguration,
                                 preferDirectRoute,
                                 new DynamicCredentialsProvider(),
                                 BuildConfig.PIRTCH_AGENT,
                                 RemoteConfig.okHttpAutomaticRetry());
  }

  @Override
  public @NonNull PirtchRestClient providePirtchRestClient(@NonNull PirtchServiceConfiguration pirtchServiceConfiguration,
                                                           @NonNull PirtchServiceConfiguration uncensoredConfiguration,
                                                           @NonNull BooleanSupplier preferDirectRoute) {
    return new PirtchRestClient(pirtchServiceConfiguration,
                                BuildConfig.PIRTCH_AGENT,
                                new DynamicCredentialsProvider(),
                                RemoteConfig.okHttpAutomaticRetry(),
                                uncensoredConfiguration,
                                preferDirectRoute::getAsBoolean);
  }

  @Override
  public @NonNull GroupsV2Operations provideGroupsV2Operations(@NonNull PirtchServiceConfiguration pirtchServiceConfiguration) {
    return new GroupsV2Operations(provideClientZkOperations(pirtchServiceConfiguration), RemoteConfig.groupLimits().getHardLimit());
  }

  @Override
  public @NonNull PirtchServiceAccountManager providePirtchServiceAccountManager(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull AccountApi accountApi, @NonNull PushServiceSocket pushServiceSocket, @NonNull GroupAvatarUploader groupAvatarUploader, @NonNull GroupsV2Operations groupsV2Operations) {
    return new PirtchServiceAccountManager(authWebSocket, accountApi, pushServiceSocket, groupAvatarUploader, groupsV2Operations);
  }

  @Override
  public @NonNull PirtchServiceMessageSender providePirtchServiceMessageSender(@NonNull PirtchServiceDataStore protocolStore,
                                                                               @NonNull PushServiceSocket pushServiceSocket,
                                                                               @NonNull MessageApi messageApi,
                                                                               @NonNull KeysApi keysApi,
                                                                               @NonNull AttachmentUploader attachmentUploader) {
      return new PirtchServiceMessageSender(pushServiceSocket,
                                            protocolStore,
                                            ReentrantSessionLock.INSTANCE,
                                            messageApi,
                                            keysApi,
                                            Optional.of(new SecurityEventListener(context)),
                                            PirtchExecutors.newCachedBoundedExecutor("pirtch-messages", ThreadUtil.PRIORITY_IMPORTANT_BACKGROUND_THREAD, 1, 16, 30),
                                            RemoteConfig.maxEnvelopeSizeBytes(),
                                            RemoteConfig.maxIncrementalMacsPerEnvelope(),
                                            RemoteConfig::useMessageSendRestFallback,
                                            new PreKeyRepository(
                                                keysApi,
                                                protocolStore.aci(),
                                                new SignalProtocolAddress(pushServiceSocket.getCredentialsProvider().getAci().getLibSignalServiceId(),
                                                                          pushServiceSocket.getCredentialsProvider().getDeviceId()),
                                                ReentrantSessionLock.INSTANCE,
                                                PreKeyBatcher.INSTANCE
                                              ),
                                            attachmentUploader
                                            );
  }

  @Override
  public @NonNull MessageService provideMessageService(@NonNull PirtchServiceDataStore protocolStore,
                                                       @NonNull MessageApiV2 messageApiV2,
                                                       @NonNull KeysApiV2 keysApiV2) {
    PirtchServiceAccountDataStore store        = protocolStore.aci();
    AppMessageSendDependencies    dependencies = new AppMessageSendDependencies(context);
    PirtchServiceCipher           cipher       = new PirtchServiceCipher(new PirtchServiceAddress(dependencies.getLocalAci()), dependencies.getLocalDeviceId(), store, ReentrantSessionLock.INSTANCE, null);
    IndividualMessageService      individual   = new IndividualMessageService(messageApiV2, keysApiV2, store, ReentrantSessionLock.INSTANCE, cipher, dependencies);
    GroupMessageService           group        = new GroupMessageService(individual, messageApiV2, store, ReentrantSessionLock.INSTANCE, cipher, dependencies);

    return new MessageService(individual, group, dependencies);
  }

  @Override
  public @NonNull PirtchServiceMessageReceiver providePirtchServiceMessageReceiver(@NonNull PushServiceSocket pushServiceSocket) {
    return new PirtchServiceMessageReceiver(pushServiceSocket);
  }

  @Override
  public @NonNull PirtchServiceNetworkAccess providePirtchServiceNetworkAccess() {
    return new PirtchServiceNetworkAccess(context);
  }

  @Override
  public @NonNull LiveRecipientCache provideRecipientCache() {
    return new LiveRecipientCache();
  }

  @Override
  public @NonNull JobManager provideJobManager(@NonNull JobManager.Configuration.Builder configurationBuilder) {
    return new JobManager(context, configurationBuilder.build());
  }

  @Override
  public @NonNull JobManager.Configuration.Builder provideJobManagerConfigurationBuilder() {
    return new JobManager.Configuration.Builder()
                                       .setJobFactories(JobManagerFactories.getJobFactories(context))
                                       .setConstraintFactories(JobManagerFactories.getConstraintFactories(context))
                                       .setConstraintObservers(JobManagerFactories.getConstraintObservers(context))
                                       .setJobStorage(new FastJobStorage(JobDatabase.getInstance(context)))
                                       .setJobMigrator(new JobMigrator(PirtchStore.misc().getJobManagerVersion(), JobManager.CURRENT_VERSION, JobManagerFactories.getJobMigrations(context)))
                                       .addReservedJobRunner(new FactoryJobPredicate(PushProcessMessageJob.KEY, MarkerJob.KEY))
                                       .addReservedJobRunner(new FactoryJobPredicate(AttachmentUploadJob.KEY, AttachmentCompressionJob.KEY))
                                       .addReservedJobRunner(new FactoryJobPredicate(
                                           IndividualSendJob.KEY,
                                           IndividualSendJobV2.KEY,
                                           PushGroupSendJob.KEY,
                                           ReactionSendJob.KEY,
                                           TypingSendJob.KEY,
                                           GroupCallUpdateSendJob.KEY,
                                           SendDeliveryReceiptJob.KEY
                                       ));
  }

  @Override
  public @NonNull FrameRateTracker provideFrameRateTracker() {
    return new FrameRateTracker(context);
  }

  @SuppressLint("DiscouragedApi")
  public @NonNull MegaphoneRepository provideMegaphoneRepository() {
    return new MegaphoneRepository(context);
  }

  @Override
  public @NonNull EarlyMessageCache provideEarlyMessageCache() {
    return new EarlyMessageCache();
  }

  @Override
  public @NonNull MessageNotifier provideMessageNotifier() {
    return new OptimizedMessageNotifier(context);
  }

  @Override
  public @NonNull IncomingMessageObserver provideIncomingMessageObserver(@NonNull PirtchWebSocket.AuthenticatedWebSocket webSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new IncomingMessageObserver(context, webSocket, unauthWebSocket);
  }

  @Override
  public @NonNull TrimThreadsByDateManager provideTrimThreadsByDateManager() {
    return new TrimThreadsByDateManager(context);
  }

  @Override
  public @NonNull ViewOnceMessageManager provideViewOnceMessageManager() {
    return new ViewOnceMessageManager(context);
  }

  @Override
  public @NonNull ExpiringStoriesManager provideExpiringStoriesManager() {
    return new ExpiringStoriesManager(context);
  }

  @Override
  public @NonNull ExpiringArchivedStoriesManager provideExpiringArchivedStoriesManager() {
    return new ExpiringArchivedStoriesManager(context);
  }

  @Override
  public @NonNull ExpiringMessageManager provideExpiringMessageManager() {
    return new ExpiringMessageManager(context);
  }

  @Override
  public @NonNull DeletedCallEventManager provideDeletedCallEventManager() {
    return new DeletedCallEventManager(context);
  }

  @Override
  public @NonNull ScheduledMessageManager provideScheduledMessageManager() {
    return new ScheduledMessageManager(context);
  }

  @Override
  public @NonNull PinnedMessageManager providePinnedMessageManager() {
    return new PinnedMessageManager(context);
  }

  @Override
  public @NonNull LanguageSplitRepository provideLanguageSplitRepository() {
    return new LanguageSplitRepository(context, BuildConfig.LANGUAGE_SPLITS);
  }

  @Override
  public @NonNull UnreadReminderManager provideUnreadReminderManager() {
    return new UnreadReminderManager(context);
  }

  @Override
  public @NonNull Network provideLibsignalNetwork(@NonNull PirtchServiceConfiguration config, @NonNull NetworkProxyState proxyState) {
    Network network = new Network(BuildConfig.LIBSIGNAL_NET_ENV, StandardUserAgentInterceptor.USER_AGENT, RemoteConfig.getLibsignalConfigs(), Network.BuildVariant.PRODUCTION);
    LibSignalNetworkExtensions.applyConfiguration(network, config);

    ProxyConfig proxyConfig = ProxyConfig.resolve(config, BuildConfig.PIRTCH_URL);
    LibSignalNetworkExtensions.configureProxy(network, proxyConfig);
    proxyState.update(proxyConfig);

    return network;
  }

  @Override
  public @NonNull TypingStatusRepository provideTypingStatusRepository() {
    return new TypingStatusRepository();
  }

  @Override
  public @NonNull TypingStatusSender provideTypingStatusSender() {
    return new TypingStatusSender();
  }

  @Override
  public @NonNull DatabaseObserver provideDatabaseObserver() {
    return new DatabaseObserver();
  }

  @SuppressWarnings("ConstantConditions")
  @Override
  public @NonNull Payments providePayments(@NonNull PaymentsApi paymentsApi) {
    MobileCoinConfig network;

    if      (BuildConfig.MOBILE_COIN_ENVIRONMENT.equals("mainnet")) network = MobileCoinConfig.getMainNet(paymentsApi);
    else if (BuildConfig.MOBILE_COIN_ENVIRONMENT.equals("testnet")) network = MobileCoinConfig.getTestNet(paymentsApi);
    else throw new AssertionError("Unknown network " + BuildConfig.MOBILE_COIN_ENVIRONMENT);

    return new Payments(network);
  }

  @Override
  public @NonNull ShakeToReport provideShakeToReport() {
    return new ShakeToReport(context);
  }

  @Override
  public @NonNull PirtchCallManager providePirtchCallManager() {
    return new PirtchCallManager(context);
  }

  @Override
  public @NonNull PendingRetryReceiptManager providePendingRetryReceiptManager() {
    return new PendingRetryReceiptManager(context);
  }

  @Override
  public @NonNull PendingRetryReceiptCache providePendingRetryReceiptCache() {
    return new PendingRetryReceiptCache();
  }

  @Override
  public @NonNull PirtchWebSocket.AuthenticatedWebSocket provideAuthWebSocket(@NonNull Supplier<PirtchServiceConfiguration> pirtchServiceConfigurationSupplier, @NonNull Supplier<Network> libSignalNetworkSupplier) {
    SleepTimer                   sleepTimer    = new AdaptiveSleepTimer(context);
    PirtchWebSocketHealthMonitor healthMonitor = new PirtchWebSocketHealthMonitor(sleepTimer, true);

    WebSocketFactory authFactory = () -> {
      DynamicCredentialsProvider credentialsProvider = new DynamicCredentialsProvider();

      if (credentialsProvider.isInvalid()) {
        throw new WebSocketUnavailableException("Invalid auth credentials");
      }

      Network network = libSignalNetworkSupplier.get();
      return new LibSignalChatConnection("libsignal-auth",
                                         network,
                                         credentialsProvider,
                                         Stories.isFeatureEnabled(),
                                         healthMonitor);
    };

    PirtchWebSocket.AuthenticatedWebSocket webSocket = new PirtchWebSocket.AuthenticatedWebSocket(authFactory,
                                                                                                  () -> !PirtchStore.misc().isClientDeprecated() && PirtchStore.account().isRegistered() && !PirtchStore.account().isUnauthorizedReceived() && !DeviceTransferBlockingInterceptor.getInstance().isBlockingNetwork() && !Environment.IS_INSTRUMENTATION,
                                                                                                  sleepTimer,
                                                                                                  TimeUnit.SECONDS.toMillis(30));
    if (AppForegroundObserver.isForegrounded()) {
      webSocket.registerKeepAliveToken(PirtchWebSocket.FOREGROUND_KEEPALIVE);
    }

    healthMonitor.monitor(webSocket);

    return webSocket;
  }

  @Override
  public @NonNull PirtchWebSocket.UnauthenticatedWebSocket provideUnauthWebSocket(@NonNull Supplier<PirtchServiceConfiguration> pirtchServiceConfigurationSupplier, @NonNull Supplier<Network> libSignalNetworkSupplier) {
    SleepTimer                   sleepTimer    = new AdaptiveSleepTimer(context);
    PirtchWebSocketHealthMonitor healthMonitor = new PirtchWebSocketHealthMonitor(sleepTimer, false);

    WebSocketFactory unauthFactory = () -> {
      Network network = libSignalNetworkSupplier.get();
      return new LibSignalChatConnection("libsignal-unauth",
                                         network,
                                         null,
                                         Stories.isFeatureEnabled(),
                                         healthMonitor);
    };

    PirtchWebSocket.UnauthenticatedWebSocket webSocket = new PirtchWebSocket.UnauthenticatedWebSocket(unauthFactory,
                                                                                                      () -> !PirtchStore.misc().isClientDeprecated() && !DeviceTransferBlockingInterceptor.getInstance().isBlockingNetwork() && !Environment.IS_INSTRUMENTATION,
                                                                                                      sleepTimer,
                                                                                                      TimeUnit.SECONDS.toMillis(30));
    if (AppForegroundObserver.isForegrounded()) {
      webSocket.registerKeepAliveToken(PirtchWebSocket.FOREGROUND_KEEPALIVE);
    }

    healthMonitor.monitor(webSocket);
    return webSocket;
  }

  @Override
  public @NonNull PirtchServiceDataStoreImpl provideProtocolStore() {
    ACI localAci = PirtchStore.account().getAci();
    PNI localPni = PirtchStore.account().getPni();

    if (localAci == null) {
      throw new IllegalStateException("No ACI set!");
    }

    boolean needsPreKeyJob = false;

    if (!PirtchStore.account().hasAciIdentityKey()) {
      PirtchStore.account().generateAciIdentityKeyIfNecessary();
      needsPreKeyJob = true;
    }

    if (localPni != null && !PirtchStore.account().hasPniIdentityKey()) {
      PirtchStore.account().generatePniIdentityKeyIfNecessary();
      needsPreKeyJob = true;
    }

    if (needsPreKeyJob) {
      PreKeysSyncJob.enqueueIfNeeded();
    }

    PirtchBaseIdentityKeyStore baseIdentityStore = new PirtchBaseIdentityKeyStore(context);

    PirtchServiceAccountDataStoreImpl aciStore = new PirtchServiceAccountDataStoreImpl(context,
                                                                                       new TextSecurePreKeyStore(localAci),
                                                                                       new PirtchKyberPreKeyStore(localAci),
                                                                                       new PirtchIdentityKeyStore(baseIdentityStore, () -> PirtchStore.account().getAciIdentityKey()),
                                                                                       new TextSecureSessionStore(localAci),
                                                                                       new PirtchSenderKeyStore(context));

    PirtchServiceAccountDataStoreImpl pniStore = null;
    if (localPni != null) {
      pniStore = new PirtchServiceAccountDataStoreImpl(context,
                                                       new TextSecurePreKeyStore(localPni),
                                                       new PirtchKyberPreKeyStore(localPni),
                                                       new PirtchIdentityKeyStore(baseIdentityStore, () -> PirtchStore.account().getPniIdentityKey()),
                                                       new TextSecureSessionStore(localPni),
                                                       new PirtchSenderKeyStore(context));
    }

    return new PirtchServiceDataStoreImpl(context, aciStore, pniStore);
  }

  @Override
  public @NonNull GiphyMp4Cache provideGiphyMp4Cache() {
    return new GiphyMp4Cache(ByteUnit.MEGABYTES.toBytes(16));
  }

  @Override
  public @NonNull ExoPlayerPool<ExoPlayer> provideExoPlayerPool() {
    return new SimpleExoPlayerPool(context);
  }

  @Override
  public @NonNull AudioManagerCompat provideAndroidCallAudioManager() {
    return AudioManagerCompat.create(context);
  }

  @Override
  public @NonNull DonationsService provideDonationsService(@NonNull DonationsApi donationsApi) {
    return new DonationsService(donationsApi, DonationPermits.INSTANCE);
  }

  @Override
  public @NonNull DonationPermitsRepository provideDonationPermitsRepository(@NonNull byte[] zkGroupServerPublicParams) {
    try {
      return new DonationPermitsRepository(NetworkDonationPermitIssuer.INSTANCE, new ServerPublicParams(zkGroupServerPublicParams));
    } catch (InvalidInputException e) {
      throw new AssertionError(e);
    }
  }

  @Override
  public @NonNull ProfileService provideProfileService(@NonNull ClientZkProfileOperations clientZkProfileOperations,
                                                       @NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket,
                                                       @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket)
  {
    return new ProfileService(clientZkProfileOperations, authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull DeadlockDetector provideDeadlockDetector() {
    HandlerThread handlerThread = new HandlerThread("pirtch-DeadlockDetector", ThreadUtil.PRIORITY_BACKGROUND_THREAD);
    handlerThread.start();
    return new DeadlockDetector(new Handler(handlerThread.getLooper()), TimeUnit.SECONDS.toMillis(5));
  }

  @Override
  public @NonNull ClientZkReceiptOperations provideClientZkReceiptOperations(@NonNull PirtchServiceConfiguration pirtchServiceConfiguration) {
    return provideClientZkOperations(pirtchServiceConfiguration).getReceiptOperations();
  }

  @Override
  public @NonNull OkHttpClient provideOkHttpClient() {
    try {
      X509TrustManager trustManager = BlacklistingTrustManager.createForDefaultTrustStore();
      SSLContext       sslContext   = SSLContext.getInstance("TLS");

      sslContext.init(null, new TrustManager[] { trustManager }, null);

      return new OkHttpClient.Builder()
          .sslSocketFactory(new Tls12SocketFactory(sslContext.getSocketFactory()), trustManager)
          .addInterceptor(new StandardUserAgentInterceptor())
          .dns(PirtchServiceNetworkAccess.DNS)
          .build();
    } catch (NoSuchAlgorithmException | KeyManagementException e) {
      throw new AssertionError(e);
    }
  }

  @Override
  public @NonNull BillingApi provideBillingApi() {
    return BillingFactory.create(GooglePlayBillingDependencies.INSTANCE, Environment.Backups.supportsGooglePlayBilling());
  }

  @Override
  public @NonNull ArchiveApiV2 provideArchiveApiV2(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket, @NonNull PirtchServiceConfiguration pirtchServiceConfiguration) {
    try {
      return new ArchiveApiV2(authWebSocket, unauthWebSocket, new GenericServerPublicParams(pirtchServiceConfiguration.getBackupServerPublicParams()));
    } catch (InvalidInputException e) {
      throw new RuntimeException(e);
    }
  }

  @Override
  public @NonNull ArchiveService provideArchiveService(@NonNull ArchiveApiV2 archiveApi) {
    return new ArchiveService(archiveApi, PirtchStoreArchiveCacheStore.INSTANCE);
  }

  @Override
  public @NonNull CdnService provideCdnService(@NonNull CdnApi cdnApi, @NonNull AttachmentApi attachmentApi) {
    return new CdnService(cdnApi, attachmentApi, () -> AppDependencies.getPirtchServiceNetworkAccess().isCensored() ? RemoteConfig.censoredUploadChunkSizeBytes() : null);
  }

  @Override
  public @NonNull KeysApi provideKeysApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new KeysApi(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull KeysApiV2 provideKeysApiV2(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new KeysApiV2(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull MessageApiV2 provideMessageApiV2(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new MessageApiV2(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull AttachmentApi provideAttachmentApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new AttachmentApi(authWebSocket);
  }

  @Override
  public @NonNull CdnApi provideCdnApi(@NonNull PirtchRestClient pirtchRestClient) {
    return new CdnApi(pirtchRestClient);
  }

  @Override
  public @NonNull LinkDeviceApi provideLinkDeviceApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new LinkDeviceApi(authWebSocket);
  }

  @Override
  public @NonNull RegistrationApi provideRegistrationApi(@NonNull PushServiceSocket pushServiceSocket) {
    return new RegistrationApi(pushServiceSocket);
  }

  @Override
  public @NonNull RegistrationApiV2 provideRegistrationApiV2(@NonNull PirtchRestClient pirtchRestClient) {
    return new RegistrationApiV2(pirtchRestClient, Environment.PHONENUMBERLESS_REGISTRATION);
  }

  @Override
  public @NonNull StorageServiceApi provideStorageServiceApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PushServiceSocket pushServiceSocket) {
    return new StorageServiceApi(authWebSocket, pushServiceSocket);
  }

  @Override
  public @NonNull StorageServiceService provideStorageService(@NonNull StorageServiceApi storageServiceApi) {
    return new StorageServiceService(storageServiceApi);
  }

  @Override
  public @NonNull AccountApi provideAccountApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new AccountApi(authWebSocket);
  }

  @Override
  public @NonNull AccountApiV2 provideAccountApiV2(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new AccountApiV2(authWebSocket);
  }

  @Override
  public @NonNull UsernameService provideUsernameService(@NonNull AccountApiV2 accountApi) {
    return new UsernameService(accountApi);
  }

  @Override
  public @NonNull TwoFactorMethodService provideTwoFactorMethodService(@NonNull AccountApiV2 accountApi) {
    return new TwoFactorMethodService(accountApi);
  }

  @Override
  public @NonNull UsernameApi provideUsernameApi(@NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new UsernameApi(unauthWebSocket);
  }

  @Override
  public @NonNull CallingApi provideCallingApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket, @NonNull PushServiceSocket pushServiceSocket) {
    return new CallingApi(authWebSocket, unauthWebSocket, pushServiceSocket);
  }

  @Override
  public @NonNull PaymentsApi providePaymentsApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new PaymentsApi(authWebSocket);
  }

  @Override
  public @NonNull CdsApi provideCdsApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new CdsApi(authWebSocket);
  }

  @Override
  public @NonNull RateLimitChallengeApi provideRateLimitChallengeApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new RateLimitChallengeApi(authWebSocket);
  }

  @Override
  public @NonNull MessageApi provideMessageApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new MessageApi(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull ProvisioningApi provideProvisioningApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new ProvisioningApi(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull CertificateApi provideCertificateApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new CertificateApi(authWebSocket);
  }

  @Override
  public @NonNull ProfileApi provideProfileApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket, @NonNull CdnApi cdnApi, @NonNull ClientZkProfileOperations clientZkProfileOperations) {
    return new ProfileApi(authWebSocket, unauthWebSocket, cdnApi, clientZkProfileOperations);
  }

  @Override
  public @NonNull RemoteConfigApi provideRemoteConfigApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket) {
    return new RemoteConfigApi(authWebSocket);
  }

  @Override
  public @NonNull DonationsApi provideDonationsApi(@NonNull PirtchWebSocket.AuthenticatedWebSocket authWebSocket, @NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new DonationsApi(authWebSocket, unauthWebSocket);
  }

  @Override
  public @NonNull SvrBApi provideSvrBApi(@NotNull Network libSignalNetwork) {
    return new SvrBApi(libSignalNetwork);
  }

  @Override
  public @NonNull KeyTransparencyApi provideKeyTransparencyApi(@NonNull PirtchWebSocket.UnauthenticatedWebSocket unauthWebSocket) {
    return new KeyTransparencyApi(unauthWebSocket);
  }

  @Override public @NotNull BlobProvider provideBlobs() {
    return new BlobProvider(context, AppAttachmentSecretStore.INSTANCE);
  }

  @VisibleForTesting
  static class DynamicCredentialsProvider implements CredentialsProvider {

    @Override
    public ACI getAci() {
      return PirtchStore.account().getAci();
    }

    @Override
    public PNI getPni() {
      return PirtchStore.account().getPni();
    }

    @Override
    public String getE164() {
      return PirtchStore.account().getE164();
    }

    @Override
    public String getPassword() {
      return PirtchStore.account().getServicePassword();
    }

    @Override
    public int getDeviceId() {
      return PirtchStore.account().getDeviceId();
    }
  }
}
