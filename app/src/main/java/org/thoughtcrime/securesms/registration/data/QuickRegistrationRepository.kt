/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.registration.data

import android.net.Uri
import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okio.ByteString.Companion.toByteString
import org.pirtch.core.util.Base64.decode
import org.pirtch.core.util.isNotNullOrBlank
import org.pirtch.core.util.logging.Log
import org.signal.libsignal.protocol.InvalidKeyException
import org.signal.libsignal.provisioning.ProvisioningPublicKey
import org.pirtch.network.NetworkResult
import org.pirtch.registration.proto.RegistrationProvisionMessage
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.whispersystems.pirtchservice.api.provisioning.RestoreMethod
import java.io.IOException
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.seconds

/**
 * Helpers for quickly re-registering on a new device with the old device.
 */
object QuickRegistrationRepository {
  private val TAG = Log.tag(QuickRegistrationRepository::class)

  private const val REREG_URI_HOST = "rereg"

  fun isValidReRegistrationQr(data: String): Boolean {
    val uri = Uri.parse(data)

    if (!uri.isHierarchical) {
      return false
    }

    val ephemeralId: String? = uri.getQueryParameter("uuid")
    val publicKeyEncoded: String? = uri.getQueryParameter("pub_key")
    return uri.host == REREG_URI_HOST && ephemeralId.isNotNullOrBlank() && publicKeyEncoded.isNotNullOrBlank()
  }

  /**
   * Whether the new device that generated [data] can handle this account. A phone-numberless account can only be
   * transferred to a new device that advertises [Capability.Numberless].
   */
  fun isNewDeviceCompatible(data: String): Boolean {
    if (!PirtchStore.account.isPhoneNumberless) {
      return true
    }

    return Capability.Numberless in Uri.parse(data).getCapabilities()
  }

  /**
   * Accepts both standard and url-safe base64, with or without padding.
   */
  @VisibleForTesting
  fun parsePublicKey(uri: Uri): ProvisioningPublicKey? {
    val publicKeyEncoded: String = uri.getQueryParameter("pub_key") ?: return null
    return ProvisioningPublicKey(decode(publicKeyEncoded))
  }

  private fun Uri.getCapabilities(): Set<Capability> {
    return this.getQueryParameter("capabilities")
      ?.split(",")
      ?.mapNotNull { value -> Capability.entries.firstOrNull { it.value == value } }
      ?.toSet()
      ?: emptySet()
  }

  /**
   * Send registration provisioning message to new device.
   */
  fun transferAccount(reRegisterUri: String, restoreMethodToken: String): TransferAccountResult {
    if (!isValidReRegistrationQr(reRegisterUri)) {
      Log.w(TAG, "Invalid quick re-register qr data")
      return TransferAccountResult.FAILED
    }

    if (!isNewDeviceCompatible(reRegisterUri)) {
      Log.w(TAG, "New device cannot accept a phone-numberless account")
      return TransferAccountResult.NEW_DEVICE_OUTDATED
    }

    val e164 = PirtchStore.account.e164
    val pniIdentityKey = PirtchStore.account.pniIdentityKeyOrNull

    val uri = Uri.parse(reRegisterUri)

    try {
      val ephemeralId: String? = uri.getQueryParameter("uuid")
      val publicKey: ProvisioningPublicKey? = parsePublicKey(uri)

      if (ephemeralId == null || publicKey == null) {
        Log.w(TAG, "Invalid link data hasId: ${ephemeralId != null} hasKey: ${publicKey != null}")
        return TransferAccountResult.FAILED
      }

      PirtchNetwork
        .provisioningApi
        .sendReRegisterDeviceProvisioningMessage(
          ephemeralId,
          publicKey,
          RegistrationProvisionMessage(
            e164 = e164,
            aci = PirtchStore.account.requireAci().toByteString(),
            accountEntropyPool = PirtchStore.account.accountEntropyPool.value,
            pin = PirtchStore.svr.pin,
            platform = RegistrationProvisionMessage.Platform.ANDROID,
            backupTimestampMs = PirtchStore.backup.lastBackupTime.coerceAtLeast(0L).takeIf { it > 0 },
            tier = when (PirtchStore.backup.backupTier) {
              MessageBackupTier.PAID -> RegistrationProvisionMessage.Tier.PAID
              MessageBackupTier.FREE -> RegistrationProvisionMessage.Tier.FREE
              null -> null
            },
            backupSizeBytes = if (PirtchStore.backup.backupTier == MessageBackupTier.PAID) PirtchDatabase.attachments.getPaidEstimatedArchiveMediaSize().takeIf { it > 0 } else null,
            restoreMethodToken = restoreMethodToken,
            aciIdentityKeyPublic = PirtchStore.account.aciIdentityKey.publicKey.serialize().toByteString(),
            aciIdentityKeyPrivate = PirtchStore.account.aciIdentityKey.privateKey.serialize().toByteString(),
            pniIdentityKeyPublic = pniIdentityKey?.publicKey?.serialize()?.toByteString(),
            pniIdentityKeyPrivate = pniIdentityKey?.privateKey?.serialize()?.toByteString(),
            backupVersion = PirtchStore.backup.lastBackupProtoVersion
          )
        )
        .successOrThrow()

      Log.i(TAG, "Re-registration provisioning message sent")
    } catch (e: IOException) {
      Log.w(TAG, "Exception re-registering new device", e)
      return TransferAccountResult.FAILED
    } catch (e: InvalidKeyException) {
      Log.w(TAG, "Exception re-registering new device", e)
      return TransferAccountResult.FAILED
    }

    return TransferAccountResult.SUCCESS
  }

  /**
   * Sets the restore method enum for the old device to retrieve and update their UI with.
   */
  suspend fun setRestoreMethodForOldDevice(restoreMethod: RestoreMethod) {
    val restoreMethodToken = PirtchStore.registration.restoreMethodToken

    if (restoreMethodToken != null) {
      withContext(Dispatchers.IO) {
        Log.d(TAG, "Setting restore method ***${restoreMethodToken.takeLast(4)}: $restoreMethod")
        var retries = 3
        var result: NetworkResult<Unit>? = null
        while (retries-- > 0 && result !is NetworkResult.Success) {
          Log.d(TAG, "Setting method, retries remaining: $retries")
          result = AppDependencies.registrationApi.setRestoreMethod(restoreMethodToken, restoreMethod)

          if (result !is NetworkResult.Success) {
            delay(1.seconds)
          }
        }

        if (result is NetworkResult.Success) {
          Log.i(TAG, "Restore method set successfully")
          PirtchStore.registration.restoreMethodToken = null
        } else {
          Log.w(TAG, "Restore method set failed", result?.getCause())
        }
      }
    }
  }

  /**
   * Gets the restore method used by the new device to update UI with. This is a long polling operation.
   */
  suspend fun waitForRestoreMethodSelectionOnNewDevice(restoreMethodToken: String): RestoreMethod {
    var retries = 5
    var result: NetworkResult<RestoreMethod>? = null

    Log.d(TAG, "Waiting for restore method with token: ***${restoreMethodToken.takeLast(4)}")
    while (retries-- > 0 && result !is NetworkResult.Success && coroutineContext.isActive) {
      Log.d(TAG, "Waiting, remaining tries: $retries")
      result = PirtchNetwork.provisioningApi.waitForRestoreMethod(restoreMethodToken)
      Log.d(TAG, "Result: $result")
    }

    if (result is NetworkResult.Success) {
      Log.i(TAG, "Restore method selected on new device ${result.result}")
      return result.result
    } else {
      Log.w(TAG, "Failed to determine restore method, using DECLINE")
      return RestoreMethod.DECLINE
    }
  }

  enum class TransferAccountResult {
    SUCCESS,
    FAILED,
    NEW_DEVICE_OUTDATED
  }

  private enum class Capability(val value: String) {
    Numberless("nopni")
  }
}
