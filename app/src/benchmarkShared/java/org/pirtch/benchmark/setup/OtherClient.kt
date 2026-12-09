/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.benchmark.setup

import org.pirtch.benchmark.setup.Generator.toEnvelope
import org.pirtch.core.models.ServiceId
import org.pirtch.network.crypto.SealedSenderAccess
import org.pirtch.network.crypto.UnidentifiedAccess
import org.signal.libsignal.protocol.IdentityKey
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.state.SenderKeyRecord
import org.signal.libsignal.protocol.state.IdentityKeyStore
import org.signal.libsignal.protocol.state.IdentityKeyStore.IdentityChange
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SessionRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.signal.libsignal.protocol.util.KeyHelper
import org.signal.libsignal.zkgroup.groups.GroupMasterKey
import org.signal.libsignal.zkgroup.profiles.ProfileKey
import org.thoughtcrime.securesms.crypto.ProfileKeyUtil
import org.thoughtcrime.securesms.crypto.ReentrantSessionLock
import org.thoughtcrime.securesms.crypto.SealedSenderAccessUtil
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.RecipientIds
import org.whispersystems.pirtchservice.api.PirtchServiceAccountDataStore
import org.whispersystems.pirtchservice.api.PirtchSessionLock
import org.whispersystems.pirtchservice.api.crypto.EnvelopeContent
import org.whispersystems.pirtchservice.api.crypto.PirtchServiceCipher
import org.whispersystems.pirtchservice.api.crypto.PirtchSessionBuilder
import org.whispersystems.pirtchservice.api.push.DistributionId
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress
import org.whispersystems.pirtchservice.internal.push.Envelope
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds

/**
 * This is a "fake" client that can start a session with the running app's user, referred to as Alice in this
 * code.
 */
class OtherClient(val serviceId: ServiceId, val e164: String, val identityKeyPair: IdentityKeyPair, val profileKey: ProfileKey) {

  private val serviceAddress = PirtchServiceAddress(serviceId, e164)
  private val registrationId = KeyHelper.generateRegistrationId(false)
  private val aciStore = BobPirtchServiceAccountDataStore(registrationId, identityKeyPair)
  private val senderCertificate = Harness.createCertificateFor(serviceId.rawUuid, e164, 1, identityKeyPair.publicKey.publicKey, System.currentTimeMillis().milliseconds + 30.days)
  private val sessionLock = object : PirtchSessionLock {
    private val lock = ReentrantLock()

    override fun acquire(): PirtchSessionLock.Lock {
      lock.lock()
      return PirtchSessionLock.Lock { lock.unlock() }
    }
  }

  /** Inspired by PirtchServiceMessageSender#getEncryptedMessage */
  fun encrypt(envelopeContent: EnvelopeContent): Envelope {
    return encrypt(envelopeContent, envelopeContent.content.get().dataMessage!!.timestamp!!)
  }

  fun encrypt(envelopeContent: EnvelopeContent, timestamp: Long): Envelope {
    val cipher = PirtchServiceCipher(serviceAddress, 1, aciStore, sessionLock, null)

    if (!aciStore.containsSession(getAliceProtocolAddress())) {
      val sessionBuilder = PirtchSessionBuilder(sessionLock, SessionBuilder(aciStore, getAliceProtocolAddress(), SignalProtocolAddress(serviceAddress.identifier, 1)))
      sessionBuilder.process(getAlicePreKeyBundle())
    }

    return cipher.encrypt(getAliceProtocolAddress(), getAliceUnidentifiedAccess(), envelopeContent)
      .toEnvelope(timestamp, getAliceServiceId())
  }

  fun decrypt(envelope: Envelope, serverDeliveredTimestamp: Long) {
    val cipher = PirtchServiceCipher(serviceAddress, 1, aciStore, sessionLock, SealedSenderAccessUtil.getCertificateValidator())
    cipher.decrypt(envelope, serverDeliveredTimestamp)
  }

  /**
   * Completes the Pirtch session handshake by having Alice (the app) encrypt a reply
   * to this client, then decrypting it. This establishes a proper double-ratchet session
   * on both sides.
   *
   * Must be called after this client's initial PreKeyMessage has been processed by Alice.
   */
  fun completeSession() {
    val aliceAddress = PirtchServiceAddress(Harness.SELF_ACI, Harness.SELF_E164)
    val aliceCipher = PirtchServiceCipher(aliceAddress, 1, AppDependencies.protocolStore.aci(), ReentrantSessionLock.INSTANCE, null)

    val bobProtocolAddress = SignalProtocolAddress(serviceId.toString(), 1)
    val now = System.currentTimeMillis()
    val content = Generator.encryptedTextMessage(now)

    val recipientId = RecipientIds.from(PirtchServiceAddress(serviceId, e164))
    val sealedSenderAccess = SealedSenderAccessUtil.getSealedSenderAccessFor(Recipient.resolved(recipientId))

    val outgoing = aliceCipher.encrypt(bobProtocolAddress, sealedSenderAccess, content)
    val envelope = outgoing.toEnvelope(now, serviceId)

    decrypt(envelope, now)
  }

  fun generateInboundEnvelopes(count: Int): List<Envelope> {
    val envelopes = ArrayList<Envelope>(count)
    var now = System.currentTimeMillis()
    for (i in 0 until count) {
      envelopes += encrypt(Generator.encryptedTextMessage(now))
      now += 3
    }

    return envelopes
  }

  fun generateInboundDeliveryReceipts(messageTimestamps: List<Long>): List<Envelope> {
    return generateInboundReceipts(messageTimestamps, Generator::encryptedDeliveryReceipt)
  }

  fun generateInboundReadReceipts(messageTimestamps: List<Long>): List<Envelope> {
    return generateInboundReceipts(messageTimestamps, Generator::encryptedReadReceipt)
  }

  private fun generateInboundReceipts(messageTimestamps: List<Long>, receiptFactory: (Long, List<Long>) -> EnvelopeContent): List<Envelope> {
    val envelopes = ArrayList<Envelope>(messageTimestamps.size)
    var now = System.currentTimeMillis()
    for (messageTimestamp in messageTimestamps) {
      envelopes += encrypt(receiptFactory(now, listOf(messageTimestamp)), now)
      now += 3
    }
    return envelopes
  }

  fun generateInboundGroupEnvelopes(count: Int, groupMasterKey: GroupMasterKey): List<Envelope> {
    val envelopes = ArrayList<Envelope>(count)
    var now = System.currentTimeMillis()
    for (i in 0 until count) {
      envelopes += encrypt(Generator.encryptedTextMessage(now, groupMasterKey = groupMasterKey))
      now += 3
    }

    return envelopes
  }

  private fun getAliceServiceId(): ServiceId {
    return PirtchStore.account.requireAci()
  }

  private fun getAlicePreKeyBundle(): PreKeyBundle {
    val aliceSignedPreKeyRecord = PirtchDatabase.signedPreKeys.getAll(getAliceServiceId()).first()

    val aliceSignedKyberPreKeyRecord = PirtchDatabase.kyberPreKeys.getAllLastResort(getAliceServiceId()).first().record

    return PreKeyBundle(
      registrationId = PirtchStore.account.registrationId,
      deviceId = 1,
      preKeyId = PreKeyBundle.NULL_PRE_KEY_ID,
      preKeyPublic = null,
      signedPreKeyId = aliceSignedPreKeyRecord.id,
      signedPreKeyPublic = aliceSignedPreKeyRecord.keyPair.publicKey,
      signedPreKeySignature = aliceSignedPreKeyRecord.signature,
      identityKey = getAlicePublicKey(),
      kyberPreKeyId = aliceSignedKyberPreKeyRecord.id,
      kyberPreKeyPublic = aliceSignedKyberPreKeyRecord.keyPair.publicKey,
      kyberPreKeySignature = aliceSignedKyberPreKeyRecord.signature
    )
  }

  private fun getAliceProtocolAddress(): SignalProtocolAddress {
    return SignalProtocolAddress(PirtchStore.account.requireAci().toString(), 1)
  }

  private fun getAlicePublicKey(): IdentityKey {
    return PirtchStore.account.aciIdentityKey.publicKey
  }

  private fun getAliceProfileKey(): ProfileKey {
    return ProfileKeyUtil.getSelfProfileKey()
  }

  private fun getAliceUnidentifiedAccess(): SealedSenderAccess? {
    val theirProfileKey = getAliceProfileKey()
    val themUnidentifiedAccessKey = UnidentifiedAccess(UnidentifiedAccess.deriveAccessKeyFrom(theirProfileKey), senderCertificate.serialized, false)

    return SealedSenderAccess.forIndividual(themUnidentifiedAccessKey)
  }

  private class BobPirtchServiceAccountDataStore(private val registrationId: Int, private val identityKeyPair: IdentityKeyPair) : PirtchServiceAccountDataStore {
    private var aliceSessionRecord: SessionRecord? = null

    override fun getIdentityKeyPair(): IdentityKeyPair = identityKeyPair

    override fun getLocalRegistrationId(): Int = registrationId
    override fun isTrustedIdentity(address: SignalProtocolAddress?, identityKey: IdentityKey?, direction: IdentityKeyStore.Direction?): Boolean = true
    override fun loadSession(address: SignalProtocolAddress?): SessionRecord = aliceSessionRecord ?: SessionRecord()
    override fun saveIdentity(address: SignalProtocolAddress?, identityKey: IdentityKey?): IdentityChange = IdentityChange.NEW_OR_UNCHANGED
    override fun storeSession(address: SignalProtocolAddress?, record: SessionRecord?) {
      aliceSessionRecord = record
    }
    override fun getSubDeviceSessions(name: String?): List<Int> = emptyList()
    override fun containsSession(address: SignalProtocolAddress?): Boolean = aliceSessionRecord != null
    override fun getIdentity(address: SignalProtocolAddress?): IdentityKey = PirtchStore.account.aciIdentityKey.publicKey
    override fun loadPreKey(preKeyId: Int): PreKeyRecord = throw UnsupportedOperationException()
    override fun storePreKey(preKeyId: Int, record: PreKeyRecord?) = throw UnsupportedOperationException()
    override fun containsPreKey(preKeyId: Int): Boolean = throw UnsupportedOperationException()
    override fun removePreKey(preKeyId: Int) = throw UnsupportedOperationException()
    override fun loadExistingSessions(addresses: MutableList<SignalProtocolAddress>?): MutableList<SessionRecord> = throw UnsupportedOperationException()
    override fun deleteSession(address: SignalProtocolAddress?) = throw UnsupportedOperationException()
    override fun deleteAllSessions(name: String?) = throw UnsupportedOperationException()
    override fun loadSignedPreKey(signedPreKeyId: Int): SignedPreKeyRecord = throw UnsupportedOperationException()
    override fun loadSignedPreKeys(): MutableList<SignedPreKeyRecord> = throw UnsupportedOperationException()
    override fun storeSignedPreKey(signedPreKeyId: Int, record: SignedPreKeyRecord?) = throw UnsupportedOperationException()
    override fun containsSignedPreKey(signedPreKeyId: Int): Boolean = throw UnsupportedOperationException()
    override fun removeSignedPreKey(signedPreKeyId: Int) = throw UnsupportedOperationException()
    override fun loadKyberPreKey(kyberPreKeyId: Int): KyberPreKeyRecord = throw UnsupportedOperationException()
    override fun loadKyberPreKeys(): MutableList<KyberPreKeyRecord> = throw UnsupportedOperationException()
    override fun storeKyberPreKey(kyberPreKeyId: Int, record: KyberPreKeyRecord?) = throw UnsupportedOperationException()
    override fun containsKyberPreKey(kyberPreKeyId: Int): Boolean = throw UnsupportedOperationException()
    override fun markKyberPreKeyUsed(kyberPreKeyId: Int, signedPreKeyId: Int, baseKey: ECPublicKey) = throw UnsupportedOperationException()
    override fun deleteAllStaleOneTimeEcPreKeys(threshold: Long, minCount: Int) = throw UnsupportedOperationException()
    override fun markAllOneTimeEcPreKeysStaleIfNecessary(staleTime: Long) = throw UnsupportedOperationException()
    override fun storeSenderKey(sender: SignalProtocolAddress?, distributionId: UUID?, record: SenderKeyRecord?) = throw UnsupportedOperationException()
    override fun loadSenderKey(sender: SignalProtocolAddress?, distributionId: UUID?): SenderKeyRecord = throw UnsupportedOperationException()
    override fun archiveSession(address: SignalProtocolAddress?) = throw UnsupportedOperationException()
    override fun getAllAddressesWithActiveSessions(addressNames: MutableList<String>?): MutableMap<SignalProtocolAddress, SessionRecord> = throw UnsupportedOperationException()
    override fun getSenderKeySharedWith(distributionId: DistributionId?): MutableSet<SignalProtocolAddress> = throw UnsupportedOperationException()
    override fun markSenderKeySharedWith(distributionId: DistributionId?, addresses: MutableCollection<SignalProtocolAddress>?) = throw UnsupportedOperationException()
    override fun clearSenderKeySharedWith(addresses: MutableCollection<SignalProtocolAddress>?) = throw UnsupportedOperationException()
    override fun storeLastResortKyberPreKey(kyberPreKeyId: Int, kyberPreKeyRecord: KyberPreKeyRecord) = throw UnsupportedOperationException()
    override fun removeKyberPreKey(kyberPreKeyId: Int) = throw UnsupportedOperationException()
    override fun markAllOneTimeKyberPreKeysStaleIfNecessary(staleTime: Long) = throw UnsupportedOperationException()
    override fun deleteAllStaleOneTimeKyberPreKeys(threshold: Long, minCount: Int) = throw UnsupportedOperationException()
    override fun loadLastResortKyberPreKeys(): List<KyberPreKeyRecord> = throw UnsupportedOperationException()
    override fun isMultiDevice(): Boolean = throw UnsupportedOperationException()
    override fun setMultiDevice(isMultiDevice: Boolean) = throw UnsupportedOperationException()
  }
}
