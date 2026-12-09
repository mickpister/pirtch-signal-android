package org.pirtch.benchmark.setup

import android.app.Application
import android.content.SharedPreferences
import android.preference.PreferenceManager
import kotlinx.coroutines.runBlocking
import okio.ByteString
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.Util
import org.pirtch.storage.keyvalue.CertificateType
import org.pirtch.storage.keyvalue.Skipped
import org.pirtch.storage.protos.RestoreDecisionState
import org.pirtch.storageservice.storage.protos.groups.AccessControl
import org.pirtch.storageservice.storage.protos.groups.Member
import org.pirtch.storageservice.storage.protos.groups.local.DecryptedGroup
import org.pirtch.storageservice.storage.protos.groups.local.DecryptedMember
import org.pirtch.storageservice.storage.protos.groups.local.DecryptedTimer
import org.pirtch.storageservice.storage.protos.groups.local.EnabledState
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.thoughtcrime.securesms.crypto.MasterSecretUtil
import org.thoughtcrime.securesms.crypto.PreKeyUtil
import org.thoughtcrime.securesms.crypto.ProfileKeyUtil
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.groups.GroupId
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.net.DeviceTransferBlockingInterceptor
import org.thoughtcrime.securesms.profiles.ProfileName
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientIds
import org.thoughtcrime.securesms.registration.data.AccountRegistrationResult
import org.thoughtcrime.securesms.registration.data.LocalRegistrationMetadataUtil
import org.thoughtcrime.securesms.registration.data.RegistrationData
import org.thoughtcrime.securesms.registration.data.RegistrationRepository
import org.thoughtcrime.securesms.registration.util.RegistrationUtil
import org.whispersystems.pirtchservice.api.profiles.PirtchServiceProfile
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress
import java.util.UUID
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

object TestUsers {

  private var generatedOthers: Int = 1

  fun setupSelf(): Recipient {
    val application: Application = AppDependencies.application
    DeviceTransferBlockingInterceptor.getInstance().blockNetwork()

    PreferenceManager.getDefaultSharedPreferences(application).edit().putBoolean("pref_prompted_push_registration", true).commit()
    val masterSecret = MasterSecretUtil.generateMasterSecret(application, MasterSecretUtil.UNENCRYPTED_PASSPHRASE)
    MasterSecretUtil.generateAsymmetricMasterSecret(application, masterSecret)
    val preferences: SharedPreferences = application.getSharedPreferences(MasterSecretUtil.PREFERENCES_NAME, 0)
    preferences.edit().putBoolean("passphrase_initialized", true).commit()

    PirtchStore.account.generateAciIdentityKeyIfNecessary()
    PirtchStore.account.generatePniIdentityKeyIfNecessary()

    runBlocking {
      val registrationData = RegistrationData(
        code = "123123",
        e164 = Harness.SELF_E164,
        password = Util.getSecret(18),
        registrationId = RegistrationRepository.getRegistrationId(),
        profileKey = RegistrationRepository.getProfileKey(Harness.SELF_E164),
        fcmToken = null,
        pniRegistrationId = RegistrationRepository.getPniRegistrationId(),
        recoveryPassword = "asdfasdfasdfasdf"
      )
      val remoteResult = AccountRegistrationResult(
        uuid = Harness.SELF_ACI.toString(),
        pni = UUID.randomUUID().toString(),
        storageCapable = false,
        number = Harness.SELF_E164,
        masterKey = null,
        pin = null,
        aciPreKeyCollection = RegistrationRepository.generateSignedAndLastResortPreKeys(PirtchStore.account.aciIdentityKey, PirtchStore.account.aciPreKeys),
        pniPreKeyCollection = RegistrationRepository.generateSignedAndLastResortPreKeys(PirtchStore.account.aciIdentityKey, PirtchStore.account.pniPreKeys),
        reRegistration = false
      )
      val localRegistrationData = LocalRegistrationMetadataUtil.createLocalRegistrationMetadata(PirtchStore.account.aciIdentityKey, PirtchStore.account.pniIdentityKey, registrationData, remoteResult, false)
      RegistrationRepository.registerAccountLocally(application, localRegistrationData)
    }

    PirtchStore.svr.optOut()
    PirtchStore.registration.restoreDecisionState = RestoreDecisionState.Skipped
    RegistrationUtil.maybeMarkRegistrationComplete()
    PirtchDatabase.recipients.setProfileName(Recipient.self().id, ProfileName.fromParts("Tester", "McTesterson"))
    PirtchStore.uiHints.setHasPromptedOptimizeDoze(true)
    PirtchStore.misc.ratingEnabled = false

    PreKeyUtil.generateAndStoreSignedPreKey(AppDependencies.protocolStore.aci(), PirtchStore.account.aciPreKeys)
    PreKeyUtil.generateAndStoreOneTimeEcPreKeys(AppDependencies.protocolStore.aci(), PirtchStore.account.aciPreKeys)
    PreKeyUtil.generateAndStoreOneTimeKyberPreKeys(AppDependencies.protocolStore.aci(), PirtchStore.account.aciPreKeys)

    val aliceSenderCertificate = Harness.createCertificateFor(
      uuid = Harness.SELF_ACI.rawUuid,
      e164 = Harness.SELF_E164,
      deviceId = 1,
      identityKey = PirtchStore.account.aciIdentityKey.publicKey.publicKey,
      expires = System.currentTimeMillis().milliseconds + 30.days
    )

    val aliceSenderCertificate2 = Harness.createCertificateFor(
      uuid = Harness.SELF_ACI.rawUuid,
      e164 = null,
      deviceId = 1,
      identityKey = PirtchStore.account.aciIdentityKey.publicKey.publicKey,
      expires = System.currentTimeMillis().milliseconds + 30.days
    )

    PirtchStore.certificate.setUnidentifiedAccessCertificate(CertificateType.ACI_AND_E164, aliceSenderCertificate.serialized)
    PirtchStore.certificate.setUnidentifiedAccessCertificate(CertificateType.ACI_ONLY, aliceSenderCertificate2.serialized)

    return Recipient.self()
  }

  fun setupTestRecipient(): RecipientId {
    return setupTestRecipients(1).first()
  }

  fun setupTestRecipients(othersCount: Int): List<RecipientId> {
    val others = mutableListOf<RecipientId>()
    synchronized(this) {
      if (generatedOthers + othersCount !in 0 until 1000) {
        throw IllegalArgumentException("$othersCount must be between 0 and 1000")
      }

      for (i in generatedOthers until generatedOthers + othersCount) {
        val aci = ACI.from(UUID.randomUUID())
        val recipientId = RecipientIds.from(PirtchServiceAddress(aci, "+15555551%03d".format(i)))
        PirtchDatabase.recipients.setProfileName(recipientId, ProfileName.fromParts("Buddy", "#$i"))
        PirtchDatabase.recipients.setProfileKeyIfAbsent(recipientId, ProfileKeyUtil.createNew())
        PirtchDatabase.recipients.setCapabilities(recipientId, PirtchServiceProfile.Capabilities(storage = true, storageServiceEncryptionV2 = true, usernameSyncMessages = true, optionalPhoneNumber = false, adminRemoveAndDelete = true))
        PirtchDatabase.recipients.setProfileSharing(recipientId, true)
        PirtchDatabase.recipients.markRegistered(recipientId, aci)
        val otherIdentity = IdentityKeyPair.generate()
        AppDependencies.protocolStore.aci().saveIdentity(SignalProtocolAddress(aci.toString(), 1), otherIdentity.publicKey)

        others += recipientId
      }

      generatedOthers += othersCount
    }

    return others
  }

  fun setupTestClients(othersCount: Int): List<RecipientId> {
    val others = mutableListOf<RecipientId>()
    synchronized(this) {
      for (i in 0 until othersCount) {
        val otherClient = Harness.otherClients[i]

        val recipientId = RecipientIds.from(PirtchServiceAddress(otherClient.serviceId, otherClient.e164))
        PirtchDatabase.recipients.setProfileName(recipientId, ProfileName.fromParts("Buddy", "#$i"))
        PirtchDatabase.recipients.setProfileKeyIfAbsent(recipientId, otherClient.profileKey)
        PirtchDatabase.recipients.setCapabilities(recipientId, PirtchServiceProfile.Capabilities(storage = true, storageServiceEncryptionV2 = true, usernameSyncMessages = true, optionalPhoneNumber = false, adminRemoveAndDelete = true))
        PirtchDatabase.recipients.setProfileSharing(recipientId, true)
        PirtchDatabase.recipients.markRegistered(recipientId, otherClient.serviceId)
        AppDependencies.protocolStore.aci().saveIdentity(SignalProtocolAddress(otherClient.serviceId.toString(), 1), otherClient.identityKeyPair.publicKey)

        others += recipientId
      }

      generatedOthers += othersCount
    }

    return others
  }

  fun setupGroup(withLabels: Boolean = false): GroupId.V2 {
    val members = setupTestClients(5)
    val self = Recipient.self()

    val labels = listOf("Admin", "Mod", "VIP", "Helper", "Member")
    val fullMembers = buildList {
      add(member(aci = self.requireAci()))
      addAll(
        members.mapIndexed { index, id ->
          if (withLabels) {
            member(aci = Recipient.resolved(id).requireAci(), labelString = labels[index % labels.size])
          } else {
            member(aci = Recipient.resolved(id).requireAci())
          }
        }
      )
    }

    val group = DecryptedGroup(
      title = "Title",
      avatar = "",
      disappearingMessagesTimer = DecryptedTimer(),
      accessControl = AccessControl(),
      revision = 1,
      members = fullMembers,
      pendingMembers = emptyList(),
      requestingMembers = emptyList(),
      inviteLinkPassword = ByteString.EMPTY,
      description = "Description",
      isAnnouncementGroup = EnabledState.DISABLED,
      bannedMembers = emptyList(),
      isPlaceholderGroup = false
    )

    val groupId = PirtchDatabase.groups.create(
      groupMasterKey = Harness.groupMasterKey,
      groupState = group,
      groupSendEndorsements = null
    )

    PirtchDatabase.recipients.setProfileSharing(Recipient.externalGroupExact(groupId!!).id, true)

    return groupId
  }

  private fun member(aci: ACI, role: Member.Role = Member.Role.DEFAULT, joinedAt: Int = 0, labelEmoji: String = "", labelString: String = ""): DecryptedMember {
    return DecryptedMember(
      role = role,
      aciBytes = aci.toByteString(),
      joinedAtRevision = joinedAt,
      labelEmoji = labelEmoji,
      labelString = labelString
    )
  }
}
