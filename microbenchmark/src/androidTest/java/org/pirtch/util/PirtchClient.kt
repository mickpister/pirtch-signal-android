package org.pirtch.util

import okio.ByteString.Companion.toByteString
import org.pirtch.core.models.ServiceId
import org.pirtch.core.util.Base64
import org.pirtch.core.util.toByteArray
import org.signal.libsignal.metadata.certificate.CertificateValidator
import org.signal.libsignal.metadata.certificate.SenderCertificate
import org.signal.libsignal.metadata.certificate.ServerCertificate
import org.signal.libsignal.protocol.SessionBuilder
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.ecc.ECKeyPair
import org.signal.libsignal.protocol.ecc.ECPublicKey
import org.signal.libsignal.protocol.groups.GroupSessionBuilder
import org.signal.libsignal.protocol.kem.KEMKeyPair
import org.signal.libsignal.protocol.kem.KEMKeyType
import org.signal.libsignal.protocol.message.SenderKeyDistributionMessage
import org.signal.libsignal.protocol.state.KyberPreKeyRecord
import org.signal.libsignal.protocol.state.PreKeyBundle
import org.signal.libsignal.protocol.state.PreKeyRecord
import org.signal.libsignal.protocol.state.SignedPreKeyRecord
import org.pirtch.network.crypto.SealedSenderAccess
import org.pirtch.network.crypto.UnidentifiedAccess
import org.whispersystems.pirtchservice.api.PirtchServiceAccountDataStore
import org.whispersystems.pirtchservice.api.PirtchSessionLock
import org.whispersystems.pirtchservice.api.crypto.ContentHint
import org.whispersystems.pirtchservice.api.crypto.EnvelopeContent
import org.whispersystems.pirtchservice.api.crypto.PirtchGroupSessionBuilder
import org.whispersystems.pirtchservice.api.crypto.PirtchServiceCipher
import org.whispersystems.pirtchservice.api.push.DistributionId
import org.whispersystems.pirtchservice.api.push.PirtchServiceAddress
import org.whispersystems.pirtchservice.internal.push.Content
import org.whispersystems.pirtchservice.internal.push.DataMessage
import org.whispersystems.pirtchservice.internal.push.Envelope
import org.whispersystems.pirtchservice.internal.push.OutgoingPushMessage
import org.whispersystems.pirtchservice.internal.util.Util
import java.util.Optional
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.random.Random

/**
 * An in-memory pirtch client that can encrypt and decrypt messages.
 *
 * Has a single prekey bundle that can be used to initialize a session with another client.
 */
class PirtchClient {
  companion object {
    private val trustRoot: ECKeyPair = ECKeyPair.generate()
  }

  private val lock = TestSessionLock()

  private val aci: ServiceId.ACI = ServiceId.ACI.from(UUID.randomUUID())

  private val store: PirtchServiceAccountDataStore = InMemoryPirtchServiceAccountDataStore()

  private var prekeyIndex = 0

  private val unidentifiedAccessKey: ByteArray = Util.getSecretBytes(32)

  private val senderCertificate: SenderCertificate = createCertificateFor(
    trustRoot = trustRoot,
    uuid = aci.rawUuid,
    e164 = "+${Random.nextLong(1111111111L, 9999999999L)}",
    deviceId = 1,
    identityKey = store.identityKeyPair.publicKey.publicKey,
    expires = Long.MAX_VALUE
  )

  private val cipher = PirtchServiceCipher(PirtchServiceAddress(aci), 1, store, lock, CertificateValidator(trustRoot.publicKey))

  /**
   * Sets up sessions using the [to] client's [preKeyBundles]. Note that you can only initialize a client up to 1,000 times because that's how many prekeys we have.
   */
  fun initializeSession(to: PirtchClient) {
    val address = SignalProtocolAddress(to.aci.toString(), 1)
    val localAddress = SignalProtocolAddress(aci.libSignalAci, 1)
    SessionBuilder(store, address, localAddress).process(to.createPreKeyBundle())
  }

  fun initializedGroupSession(distributionId: DistributionId): SenderKeyDistributionMessage {
    val self = SignalProtocolAddress(aci.toString(), 1)
    return PirtchGroupSessionBuilder(lock, GroupSessionBuilder(store)).create(self, distributionId.asUuid())
  }

  fun encryptUnsealedSender(to: PirtchClient): Envelope {
    val sentTimestamp = System.currentTimeMillis()

    val content = Content(
      dataMessage = DataMessage(
        body = "Test Message",
        timestamp = sentTimestamp
      )
    )

    val outgoingPushMessage: OutgoingPushMessage = cipher.encrypt(
      SignalProtocolAddress(to.aci.toString(), 1),
      SealedSenderAccess.NONE,
      EnvelopeContent.encrypted(content, ContentHint.RESENDABLE, Optional.empty())
    )

    val encryptedContent: ByteArray = Base64.decode(outgoingPushMessage.content)
    val serviceGuid = UUID.randomUUID()

    return Envelope(
      sourceServiceId = aci.toString(),
      sourceDeviceId = 1,
      destinationServiceId = to.aci.toString(),
      clientTimestamp = sentTimestamp,
      serverTimestamp = sentTimestamp,
      serverGuid = serviceGuid.toString(),
      type = Envelope.Type.fromValue(outgoingPushMessage.type),
      urgent = true,
      content = encryptedContent.toByteString(),
      sourceServiceIdBinary = aci.toByteString(),
      destinationServiceIdBinary = to.aci.toByteString(),
      serverGuidBinary = serviceGuid.toByteArray().toByteString()
    )
  }

  fun encryptSealedSender(to: PirtchClient): Envelope {
    val sentTimestamp = System.currentTimeMillis()

    val content = Content(
      dataMessage = DataMessage(
        body = "Test Message",
        timestamp = sentTimestamp
      )
    )

    val outgoingPushMessage: OutgoingPushMessage = cipher.encrypt(
      SignalProtocolAddress(to.aci.toString(), 1),
      SealedSenderAccess.forIndividual(UnidentifiedAccess(to.unidentifiedAccessKey, senderCertificate.serialized, false)),
      EnvelopeContent.encrypted(content, ContentHint.RESENDABLE, Optional.empty())
    )

    val encryptedContent: ByteArray = Base64.decode(outgoingPushMessage.content)
    val serverGuid = UUID.randomUUID()

    return Envelope(
      sourceServiceId = aci.toString(),
      sourceDeviceId = 1,
      destinationServiceId = to.aci.toString(),
      clientTimestamp = sentTimestamp,
      serverTimestamp = sentTimestamp,
      serverGuid = serverGuid.toString(),
      type = Envelope.Type.fromValue(outgoingPushMessage.type),
      urgent = true,
      content = encryptedContent.toByteString(),
      sourceServiceIdBinary = aci.toByteString(),
      destinationServiceIdBinary = to.aci.toByteString(),
      serverGuidBinary = serverGuid.toByteArray().toByteString()
    )
  }

  fun multiEncryptSealedSender(distributionId: DistributionId, others: List<PirtchClient>, groupId: Optional<ByteArray>): ByteArray {
    val sentTimestamp = System.currentTimeMillis()

    val content = Content(
      dataMessage = DataMessage(
        body = "Test Message",
        timestamp = sentTimestamp
      )
    )
    val destinations = others.map { other ->
      SignalProtocolAddress(other.aci.toString(), 1)
    }
    val sessionMap = store.getAllAddressesWithActiveSessions(destinations.map { it.name })

    return cipher.encryptForGroup(distributionId, destinations, sessionMap, senderCertificate, content.encode(), ContentHint.DEFAULT, groupId)
  }

  fun decryptMessage(envelope: Envelope) {
    cipher.decrypt(envelope, System.currentTimeMillis())
  }

  private fun createPreKeyBundle(): PreKeyBundle {
    val prekeyId = prekeyIndex++
    val preKeyRecord = PreKeyRecord(prekeyId, ECKeyPair.generate())
    val signedPreKeyPair = ECKeyPair.generate()
    val signedPreKeySignature = store.identityKeyPair.privateKey.calculateSignature(signedPreKeyPair.publicKey.serialize())

    val kyberPair = KEMKeyPair.generate(KEMKeyType.KYBER_1024)
    val kyberPreKeyRecord = KyberPreKeyRecord(prekeyId, System.currentTimeMillis() - 10, kyberPair, store.identityKeyPair.privateKey.calculateSignature(kyberPair.publicKey.serialize()))

    store.storePreKey(prekeyId, preKeyRecord)
    store.storeSignedPreKey(prekeyId, SignedPreKeyRecord(prekeyId, System.currentTimeMillis(), signedPreKeyPair, signedPreKeySignature))

    store.storeKyberPreKey(prekeyId, kyberPreKeyRecord)

    return PreKeyBundle(
      registrationId = prekeyId,
      deviceId = 1,
      preKeyId = prekeyId,
      preKeyPublic = preKeyRecord.keyPair.publicKey,
      signedPreKeyId = prekeyId,
      signedPreKeyPublic = signedPreKeyPair.publicKey,
      signedPreKeySignature = signedPreKeySignature,
      identityKey = store.identityKeyPair.publicKey,
      kyberPreKeyId = kyberPreKeyRecord.id,
      kyberPreKeyPublic = kyberPreKeyRecord.keyPair.publicKey,
      kyberPreKeySignature = kyberPreKeyRecord.signature
    )
  }
}

private fun createCertificateFor(trustRoot: ECKeyPair, uuid: UUID, e164: String, deviceId: Int, identityKey: ECPublicKey, expires: Long): SenderCertificate {
  val serverKey: ECKeyPair = ECKeyPair.generate()
  val serverCertificate = ServerCertificate(trustRoot.privateKey, 1, serverKey.publicKey)
  return serverCertificate.issue(serverKey.privateKey, uuid.toString(), Optional.of(e164), deviceId, identityKey, expires)
}

private class TestSessionLock : PirtchSessionLock {
  val lock = ReentrantLock()

  override fun acquire(): PirtchSessionLock.Lock {
    lock.lock()
    return PirtchSessionLock.Lock { lock.unlock() }
  }
}
