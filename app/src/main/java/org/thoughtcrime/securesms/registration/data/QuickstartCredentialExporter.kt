/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.registration.data

import android.content.Context
import android.util.Base64
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import java.io.File

/**
 * Exports current account registration credentials to a JSON file
 * that can be used with quickstart builds.
 */
object QuickstartCredentialExporter {

  private val TAG = Log.tag(QuickstartCredentialExporter::class.java)

  private val json = Json { prettyPrint = true }

  fun export(context: Context): File {
    val aci = PirtchStore.account.requireAci()
    val pni = PirtchStore.account.requirePni()
    val e164 = PirtchStore.account.requireE164()
    val servicePassword = PirtchStore.account.servicePassword ?: error("No service password")

    val aciIdentityKeyPair = PirtchStore.account.aciIdentityKey
    val pniIdentityKeyPair = PirtchStore.account.pniIdentityKey

    val aciSignedPreKey = AppDependencies.protocolStore.aci().loadSignedPreKey(PirtchStore.account.aciPreKeys.activeSignedPreKeyId)
    val aciLastResortKyberPreKey = AppDependencies.protocolStore.aci().loadKyberPreKey(PirtchStore.account.aciPreKeys.lastResortKyberPreKeyId)
    val pniSignedPreKey = AppDependencies.protocolStore.pni().loadSignedPreKey(PirtchStore.account.pniPreKeys.activeSignedPreKeyId)
    val pniLastResortKyberPreKey = AppDependencies.protocolStore.pni().loadKyberPreKey(PirtchStore.account.pniPreKeys.lastResortKyberPreKeyId)

    val self = Recipient.self()
    val profileKey = self.profileKey ?: error("No profile key")
    val profileName = self.profileName

    val credentials = QuickstartCredentials(
      aci = aci.toString(),
      pni = pni.toString(),
      e164 = e164,
      servicePassword = servicePassword,
      aciIdentityKeyPair = Base64.encodeToString(aciIdentityKeyPair.serialize(), Base64.NO_WRAP),
      pniIdentityKeyPair = Base64.encodeToString(pniIdentityKeyPair.serialize(), Base64.NO_WRAP),
      aciSignedPreKey = Base64.encodeToString(aciSignedPreKey.serialize(), Base64.NO_WRAP),
      aciLastResortKyberPreKey = Base64.encodeToString(aciLastResortKyberPreKey.serialize(), Base64.NO_WRAP),
      pniSignedPreKey = Base64.encodeToString(pniSignedPreKey.serialize(), Base64.NO_WRAP),
      pniLastResortKyberPreKey = Base64.encodeToString(pniLastResortKyberPreKey.serialize(), Base64.NO_WRAP),
      profileKey = Base64.encodeToString(profileKey, Base64.NO_WRAP),
      registrationId = PirtchStore.account.registrationId,
      pniRegistrationId = PirtchStore.account.pniRegistrationId,
      profileGivenName = profileName.givenName,
      profileFamilyName = profileName.familyName,
      accountEntropyPool = PirtchStore.account.accountEntropyPool.value
    )

    val outputDir = context.getExternalFilesDir(null) ?: error("No external files directory")
    val outputFile = File(outputDir, "quickstart-credentials.json")
    outputFile.writeText(json.encodeToString(credentials))

    Log.i(TAG, "Exported quickstart credentials to ${outputFile.absolutePath}")
    return outputFile
  }
}
