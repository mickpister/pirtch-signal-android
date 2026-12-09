package org.thoughtcrime.securesms.keyvalue

import android.app.Application
import androidx.annotation.VisibleForTesting
import androidx.preference.PreferenceDataStore
import org.pirtch.remoteconfig.RemoteConfig
import org.pirtch.storage.keyvalue.ApkUpdateValues
import org.pirtch.storage.keyvalue.CallQualityValues
import org.pirtch.storage.keyvalue.CertificateValues
import org.pirtch.storage.keyvalue.EmojiValues
import org.pirtch.storage.keyvalue.ImageEditorValues
import org.pirtch.storage.keyvalue.KeyValueDatabase
import org.pirtch.storage.keyvalue.KeyValueStore
import org.pirtch.storage.keyvalue.LabsValues
import org.pirtch.storage.keyvalue.NotificationProfileValues
import org.pirtch.storage.keyvalue.OnboardingValues
import org.pirtch.storage.keyvalue.PhoneNumberPrivacyValues
import org.pirtch.storage.keyvalue.PinValues
import org.pirtch.storage.keyvalue.ProxyValues
import org.pirtch.storage.keyvalue.RegistrationValues
import org.pirtch.storage.keyvalue.ReleaseChannelValues
import org.pirtch.storage.keyvalue.RemoteConfigValues
import org.pirtch.storage.keyvalue.PirtchPreferenceDataStore
import org.pirtch.storage.keyvalue.StorageServiceValues
import org.pirtch.storage.keyvalue.SvrValues
import org.pirtch.storage.keyvalue.TooltipValues
import org.pirtch.storage.keyvalue.UiHintValues
import org.thoughtcrime.securesms.lock.RegistrationLockReminders

/**
 * Simple, encrypted key-value store.
 */
class PirtchStore(context: Application, private val store: KeyValueStore) {

  val accountValues = AccountValues(store, context)
  val svrValues = SvrValues(
    store = store,
    deriveMasterKey = { account.accountEntropyPool.deriveMasterKey() }
  )
  val registrationValues = RegistrationValues(store, context)
  val pinValues = PinValues(store, context, RegistrationLockReminders.INITIAL_INTERVAL)
  val remoteConfigValues = RemoteConfigValues(store)
  val storageServiceValues = StorageServiceValues(store, svrValues)
  val uiHintValues = UiHintValues(store, context)
  val tooltipValues = TooltipValues(store, context)
  val miscValues = MiscellaneousValues(store, context)
  val internalValues = InternalValues(store)
  val emojiValues = EmojiValues(store)
  val settingsValues = SettingsValues(store, context)
  val certificateValues = CertificateValues(store, context)
  val phoneNumberPrivacyValues = PhoneNumberPrivacyValues(store) { account.isPhoneNumberless }
  val onboardingValues = OnboardingValues(store)
  val wallpaperValues = WallpaperValues(store)
  val paymentsValues = PaymentsValues(store)
  val inAppPaymentValues = InAppPaymentValues(store)
  val proxyValues = ProxyValues(store)
  val rateLimitValues = RateLimitValues(store)
  val chatColorsValues = ChatColorsValues(store)
  val imageEditorValues = ImageEditorValues(store)
  val notificationProfileValues = NotificationProfileValues(store)
  val releaseChannelValues = ReleaseChannelValues(store)
  val storyValues = StoryValues(store)
  val apkUpdateValues = ApkUpdateValues(store, context)
  val backupValues = BackupValues(store, context)
  val callQualityValues = CallQualityValues(store)
  val labsValues = LabsValues(store) { RemoteConfig.internalUser }

  init {
    PirtchStoreChangeListeners.register(this)
  }

  companion object {

    private var instance: PirtchStore? = null

    @JvmStatic
    fun init(context: Application) {
      if (instance == null) {
        synchronized(PirtchStore::class.java) {
          if (instance == null) {
            instance = PirtchStore(context, KeyValueStore(KeyValueDatabase.getInstance(context)))
          }
        }
      }
    }

    @JvmStatic
    fun onFirstEverAppLaunch() {
      account.onFirstEverAppLaunch()
      svr.onFirstEverAppLaunch()
      registration.onFirstEverAppLaunch()
      pin.onFirstEverAppLaunch()
      remoteConfig.onFirstEverAppLaunch()
      storageService.onFirstEverAppLaunch()
      uiHints.onFirstEverAppLaunch()
      tooltips.onFirstEverAppLaunch()
      misc.onFirstEverAppLaunch()
      internal.onFirstEverAppLaunch()
      emoji.onFirstEverAppLaunch()
      settings.onFirstEverAppLaunch()
      certificate.onFirstEverAppLaunch()
      phoneNumberPrivacy.onFirstEverAppLaunch()
      onboarding.onFirstEverAppLaunch()
      wallpaper.onFirstEverAppLaunch()
      payments.onFirstEverAppLaunch()
      inAppPayments.onFirstEverAppLaunch()
      proxy.onFirstEverAppLaunch()
      rateLimit.onFirstEverAppLaunch()
      chatColors.onFirstEverAppLaunch()
      imageEditor.onFirstEverAppLaunch()
      notificationProfile.onFirstEverAppLaunch()
      releaseChannel.onFirstEverAppLaunch()
      story.onFirstEverAppLaunch()
      apkUpdate.onFirstEverAppLaunch()
      backup.onFirstEverAppLaunch()
      callQuality.onFirstEverAppLaunch()
      labs.onFirstEverAppLaunch()
    }

    @JvmStatic
    val keysToIncludeInBackup: List<String>
      get() {
        return account.keysToIncludeInBackup +
          svr.keysToIncludeInBackup +
          registration.keysToIncludeInBackup +
          pin.keysToIncludeInBackup +
          remoteConfig.keysToIncludeInBackup +
          storageService.keysToIncludeInBackup +
          uiHints.keysToIncludeInBackup +
          tooltips.keysToIncludeInBackup +
          misc.keysToIncludeInBackup +
          internal.keysToIncludeInBackup +
          emoji.keysToIncludeInBackup +
          settings.keysToIncludeInBackup +
          certificate.keysToIncludeInBackup +
          phoneNumberPrivacy.keysToIncludeInBackup +
          onboarding.keysToIncludeInBackup +
          wallpaper.keysToIncludeInBackup +
          payments.keysToIncludeInBackup +
          inAppPayments.keysToIncludeInBackup +
          proxy.keysToIncludeInBackup +
          rateLimit.keysToIncludeInBackup +
          chatColors.keysToIncludeInBackup +
          imageEditor.keysToIncludeInBackup +
          notificationProfile.keysToIncludeInBackup +
          releaseChannel.keysToIncludeInBackup +
          story.keysToIncludeInBackup +
          apkUpdate.keysToIncludeInBackup +
          backup.keysToIncludeInBackup +
          callQuality.keysToIncludeInBackup +
          labs.keysToIncludeInBackup
      }

    /**
     * Forces the store to re-fetch all of it's data from the database.
     * Should only be used for testing!
     */
    @VisibleForTesting
    fun resetCache() {
      instance!!.store.resetCache()
    }

    /**
     * Swaps out the singleton for a test instance. Pass null to clear it. Should only be used for testing!
     */
    @VisibleForTesting
    fun testInject(instance: PirtchStore?) {
      Companion.instance = instance
    }

    /**
     * Restoring a backup changes the underlying disk values, so the cache needs to be reset.
     */
    @JvmStatic
    fun onPostBackupRestore() {
      instance!!.store.resetCache()
      instance!!.settingsValues.restoreLegacySharedPrefsAfterBackupRestore()
    }

    @JvmStatic
    @get:JvmName("account")
    val account: AccountValues
      get() = instance!!.accountValues

    @JvmStatic
    @get:JvmName("svr")
    val svr: SvrValues
      get() = instance!!.svrValues

    @JvmStatic
    @get:JvmName("registration")
    val registration: RegistrationValues
      get() = instance!!.registrationValues

    @JvmStatic
    @get:JvmName("pin")
    val pin: PinValues
      get() = instance!!.pinValues

    @JvmStatic
    @get:JvmName("remoteConfig")
    val remoteConfig: RemoteConfigValues
      get() = instance!!.remoteConfigValues

    @JvmStatic
    @get:JvmName("storageService")
    val storageService: StorageServiceValues
      get() = instance!!.storageServiceValues

    @JvmStatic
    @get:JvmName("uiHints")
    val uiHints: UiHintValues
      get() = instance!!.uiHintValues

    @JvmStatic
    @get:JvmName("tooltips")
    val tooltips: TooltipValues
      get() = instance!!.tooltipValues

    @JvmStatic
    @get:JvmName("misc")
    val misc: MiscellaneousValues
      get() = instance!!.miscValues

    @JvmStatic
    @get:JvmName("internal")
    val internal: InternalValues
      get() = instance!!.internalValues

    @JvmStatic
    @get:JvmName("emoji")
    val emoji: EmojiValues
      get() = instance!!.emojiValues

    @JvmStatic
    @get:JvmName("settings")
    val settings: SettingsValues
      get() = instance!!.settingsValues

    @JvmStatic
    @get:JvmName("certificate")
    val certificate: CertificateValues
      get() = instance!!.certificateValues

    @JvmStatic
    @get:JvmName("phoneNumberPrivacy")
    val phoneNumberPrivacy: PhoneNumberPrivacyValues
      get() = instance!!.phoneNumberPrivacyValues

    @JvmStatic
    @get:JvmName("onboarding")
    val onboarding: OnboardingValues
      get() = instance!!.onboardingValues

    @JvmStatic
    @get:JvmName("wallpaper")
    val wallpaper: WallpaperValues
      get() = instance!!.wallpaperValues

    @JvmStatic
    @get:JvmName("payments")
    val payments: PaymentsValues
      get() = instance!!.paymentsValues

    @JvmStatic
    @get:JvmName("inAppPayments")
    val inAppPayments: InAppPaymentValues
      get() = instance!!.inAppPaymentValues

    @JvmStatic
    @get:JvmName("proxy")
    val proxy: ProxyValues
      get() = instance!!.proxyValues

    @JvmStatic
    @get:JvmName("rateLimit")
    val rateLimit: RateLimitValues
      get() = instance!!.rateLimitValues

    @JvmStatic
    @get:JvmName("chatColors")
    val chatColors: ChatColorsValues
      get() = instance!!.chatColorsValues

    val imageEditor: ImageEditorValues
      get() = instance!!.imageEditorValues

    @JvmStatic
    @get:JvmName("notificationProfile")
    val notificationProfile: NotificationProfileValues
      get() = instance!!.notificationProfileValues

    @JvmStatic
    @get:JvmName("releaseChannel")
    val releaseChannel: ReleaseChannelValues
      get() = instance!!.releaseChannelValues

    @JvmStatic
    @get:JvmName("story")
    val story: StoryValues
      get() = instance!!.storyValues

    @JvmStatic
    @get:JvmName("apkUpdate")
    val apkUpdate: ApkUpdateValues
      get() = instance!!.apkUpdateValues

    @JvmStatic
    @get:JvmName("backup")
    val backup: BackupValues
      get() = instance!!.backupValues

    @JvmStatic
    @get:JvmName("callQuality")
    val callQuality: CallQualityValues
      get() = instance!!.callQualityValues

    @JvmStatic
    @get:JvmName("labs")
    val labs: LabsValues
      get() = instance!!.labsValues

    val groupsV2AciAuthorizationCache: GroupsV2AuthorizationPirtchStoreCache
      get() = GroupsV2AuthorizationPirtchStoreCache.createAciCache(instance!!.store)

    fun getPreferenceDataStore(): PreferenceDataStore {
      return PirtchPreferenceDataStore(instance!!.store)
    }

    /**
     * Ensures any pending writes are finished. Only intended to be called by
     * [PirtchUncaughtExceptionHandler].
     */
    @JvmStatic
    fun blockUntilAllWritesFinished() {
      instance!!.store.blockUntilAllWritesFinished()
    }
  }
}
