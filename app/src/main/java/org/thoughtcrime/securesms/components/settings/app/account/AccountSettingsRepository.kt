/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account

import kotlinx.coroutines.withContext
import org.pirtch.core.models.MasterKey
import org.pirtch.core.util.PinHashUtil
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.pirtch.core.util.logging.Log
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.keyvalue.keyboardType
import org.thoughtcrime.securesms.lock.v2.PinKeyboardType
import org.thoughtcrime.securesms.megaphone.TwoFactorReminderSchedule
import org.thoughtcrime.securesms.pin.SvrRepository
import java.io.IOException

/**
 * All of the storage and network access behind [AccountSettingsViewModel].
 */
class AccountSettingsRepository(
  private val masterKeyProvider: () -> MasterKey = { PirtchStore.svr.masterKey }
) {

  companion object {
    private val TAG = Log.tag(AccountSettingsRepository::class)
  }

  fun hasPin(): Boolean = PirtchStore.svr.hasPin() && !PirtchStore.svr.hasOptedOut()

  fun hasRestoredAep(): Boolean = PirtchStore.account.restoredAccountEntropyPool

  fun arePinRemindersEnabled(): Boolean = PirtchStore.pin.pinRemindersEnabled && PirtchStore.svr.hasPin()

  fun setPinRemindersEnabled(enabled: Boolean) {
    PirtchStore.pin.pinRemindersEnabled = enabled
  }

  fun isRegistrationLockEnabled(): Boolean = PirtchStore.svr.isRegistrationLockEnabled

  fun isUserUnregistered(): Boolean = PirtchStore.account.isUnauthorizedReceived

  fun isClientDeprecated(): Boolean = PirtchStore.misc.isClientDeprecated

  fun getPinKeyboardType(): PinKeyboardType = PirtchStore.pin.keyboardType

  fun isPhoneNumberless(): Boolean = PirtchStore.account.isPhoneNumberless

  fun getMaxTotpApps(): Int = RemoteConfig.maxTotpApps

  /**
   * How many two-factor methods of every kind the account is allowed at once. Authenticator apps share this limit with
   * passkeys, so it can be reached even when there's room left under [getMaxTotpApps].
   */
  fun getMaxTwoFactorMethods(): Int {
    return RemoteConfig.maxTwoFactorMethods
  }

  fun verifyLocalPin(pin: String): Boolean {
    val localPinHash = PirtchStore.svr.localPinHash
    if (localPinHash == null) {
      Log.w(TAG, "No local PIN hash to verify against!")
      return false
    }

    return PinHashUtil.verifyLocalPinHash(localPinHash, pin)
  }

  /**
   * Turns registration lock on or off on the service, returning whether it worked.
   */
  suspend fun setRegistrationLockEnabled(enabled: Boolean): Boolean = withContext(PirtchDispatchers.IO) {
    try {
      if (enabled) {
        SvrRepository.enableRegistrationLockForUserWithPin()
      } else {
        SvrRepository.disableRegistrationLockForUserWithPin()
      }
      true
    } catch (e: IOException) {
      Log.w(TAG, "Failed to ${if (enabled) "enable" else "disable"} registration lock.", e)
      false
    }
  }

  fun masterKey(): MasterKey {
    return masterKeyProvider()
  }

  /** Lets the two-factor reminder know whether there's anything to remind the user about. */
  fun setHasTwoFactorMethods(hasMethods: Boolean) {
    TwoFactorReminderSchedule.onMethodsObserved(hasMethods)
  }
}
