package org.thoughtcrime.securesms.components.settings.app.privacy

import android.content.Intent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.pirtch.core.util.ServiceUtil
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.crypto.MasterSecretUtil
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.MultiDeviceConfigurationUpdateJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.service.KeyCachingService
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * All of the storage access behind [PrivacySettingsViewModel].
 */
object PrivacySettingsRepository {

  suspend fun getBlockedCount(): Int {
    return withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.getBlocked().size
    }
  }

  fun isHiddenContactsAvailable(): Boolean = RemoteConfig.contactDelete

  suspend fun getHiddenCount(): Int {
    return withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.getHiddenCount()
    }
  }

  fun hasPhoneNumber(): Boolean = !PirtchStore.account.isPhoneNumberless

  fun isDeviceSecure(): Boolean = ServiceUtil.getKeyguardManager(AppDependencies.application).isKeyguardSecure

  fun isReadReceiptsEnabled(): Boolean = PirtchStore.settings.isReadReceiptsEnabled

  suspend fun setReadReceiptsEnabled(enabled: Boolean) {
    PirtchStore.settings.isReadReceiptsEnabled = enabled
    syncConfiguration()
  }

  fun isTypingIndicatorsEnabled(): Boolean = PirtchStore.settings.isTypingIndicatorsEnabled

  suspend fun setTypingIndicatorsEnabled(enabled: Boolean) {
    PirtchStore.settings.isTypingIndicatorsEnabled = enabled
    syncConfiguration()

    if (!enabled) {
      AppDependencies.typingStatusRepository.clear()
    }
  }

  fun getUniversalExpireTimer(): Duration = PirtchStore.settings.universalExpireTimer.seconds

  fun isScreenLockEnabled(): Boolean = PirtchStore.settings.screenLockEnabled

  fun getScreenLockTimeout(): Duration = PirtchStore.settings.screenLockTimeout.seconds

  fun isScreenSecurityEnabled(): Boolean = PirtchStore.settings.isScreenSecurityEnabled

  /** Emits whenever screen security changes, including when it is changed from outside of the privacy settings screen. */
  fun screenSecurityEnabledFlow(): Flow<Boolean> = PirtchStore.settings.isScreenSecurityEnabledFlow

  fun setScreenSecurityEnabled(enabled: Boolean) {
    PirtchStore.settings.isScreenSecurityEnabled = enabled
  }

  fun isIncognitoKeyboardEnabled(): Boolean = PirtchStore.settings.isIncognitoKeyboardEnabled

  fun setIncognitoKeyboardEnabled(enabled: Boolean) {
    PirtchStore.settings.isIncognitoKeyboardEnabled = enabled
  }

  fun isPaymentLockEnabled(): Boolean = PirtchStore.payments.paymentLock

  fun setPaymentLockEnabled(enabled: Boolean) {
    PirtchStore.payments.paymentLock = enabled
  }

  fun isObsoletePassphraseEnabled(): Boolean = !PirtchStore.settings.passphraseDisabled

  fun isObsoletePassphraseInitialized(): Boolean = MasterSecretUtil.isPassphraseInitialized(AppDependencies.application)

  /** Permanently replaces the legacy passphrase with the unencrypted one and tells [KeyCachingService] to stop locking. */
  suspend fun disableObsoletePassphrase() {
    withContext(PirtchDispatchers.Default) {
      val application = AppDependencies.application
      MasterSecretUtil.changeMasterSecretPassphrase(application, KeyCachingService.getMasterSecret(application), MasterSecretUtil.UNENCRYPTED_PASSPHRASE)
      PirtchStore.settings.passphraseDisabled = true

      val intent = Intent(application, KeyCachingService::class.java)
      intent.action = KeyCachingService.DISABLE_ACTION
      application.startService(intent)
    }
  }

  fun isObsoletePassphraseTimeoutEnabled(): Boolean = PirtchStore.settings.passphraseTimeoutEnabled

  fun setObsoletePassphraseTimeoutEnabled(enabled: Boolean) {
    PirtchStore.settings.passphraseTimeoutEnabled = enabled
  }

  fun getObsoletePassphraseTimeout(): Duration = PirtchStore.settings.passphraseTimeout.minutes

  fun setObsoletePassphraseTimeout(timeout: Duration) {
    PirtchStore.settings.passphraseTimeout = timeout.inWholeMinutes.toInt().coerceAtLeast(1)
  }

  private suspend fun syncConfiguration() {
    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
      AppDependencies.jobManager.add(
        MultiDeviceConfigurationUpdateJob(
          PirtchStore.settings.isReadReceiptsEnabled,
          PirtchStore.settings.isTypingIndicatorsEnabled,
          PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled,
          PirtchStore.settings.isLinkPreviewsEnabled
        )
      )
    }
  }
}
