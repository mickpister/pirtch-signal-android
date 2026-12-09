/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isNotEqualTo
import assertk.assertions.isNotNull
import assertk.assertions.isNull
import assertk.assertions.isTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.ServiceId.PNI
import org.pirtch.core.util.nullIfBlank
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageRecordUpdate
import org.thoughtcrime.securesms.storage.StorageSyncModels
import org.thoughtcrime.securesms.testing.PirtchActivityRule
import org.thoughtcrime.securesms.util.MessageTableTestUtils
import org.whispersystems.pirtchservice.api.storage.PirtchContactRecord
import org.whispersystems.pirtchservice.api.storage.pirtchAci
import org.whispersystems.pirtchservice.api.storage.pirtchPni
import org.whispersystems.pirtchservice.api.storage.toPirtchContactRecord
import org.whispersystems.pirtchservice.internal.storage.protos.ContactRecord
import java.util.UUID

@Suppress("ClassName")
@RunWith(AndroidJUnit4::class)
class RecipientTableTest_applyStorageSyncContactUpdate {
  @get:Rule
  val harness = PirtchActivityRule()

  @Test
  fun insertMessageOnVerifiedToDefault() {
    // GIVEN
    val identities = AppDependencies.protocolStore.aci().identities()
    val other = Recipient.resolved(harness.others[0])

    MmsHelper.insert(recipient = other)
    identities.setVerified(other.id, harness.othersKeys[0].publicKey, IdentityTable.VerifiedStatus.VERIFIED)

    val oldRecord: PirtchContactRecord = StorageSyncModels.localToRemoteRecord(PirtchDatabase.recipients.getRecordForSync(harness.others[0])!!).let { it.proto.contact!!.toPirtchContactRecord(it.id) }

    val newProto = oldRecord
      .proto
      .newBuilder()
      .identityState(ContactRecord.IdentityState.DEFAULT)
      .build()
    val newRecord = PirtchContactRecord(oldRecord.id, newProto)

    val update = StorageRecordUpdate<PirtchContactRecord>(oldRecord, newRecord)

    // WHEN
    val oldVerifiedStatus: IdentityTable.VerifiedStatus = identities.getIdentityRecord(other.id).get().verifiedStatus
    PirtchDatabase.recipients.applyStorageSyncContactUpdate(update, true)
    val newVerifiedStatus: IdentityTable.VerifiedStatus = identities.getIdentityRecord(other.id).get().verifiedStatus

    // THEN
    assertThat(oldVerifiedStatus).isEqualTo(IdentityTable.VerifiedStatus.VERIFIED)
    assertThat(newVerifiedStatus).isEqualTo(IdentityTable.VerifiedStatus.DEFAULT)

    val messages = MessageTableTestUtils.getMessages(PirtchDatabase.threads.getThreadIdFor(other.id)!!)
    assertThat(messages.first().isIdentityDefault).isTrue()
  }

  @Test
  fun givenARemoteRecordThatIsNotHiddenButHasAHiddenAtTimestamp_whenApplied_thenHiddenAtIsCleared() {
    val update = buildHiddenUpdate(hidden = false, hiddenAtTimestamp = 1234)

    PirtchDatabase.recipients.applyStorageSyncContactUpdate(update, true)

    assertThat(PirtchDatabase.recipients.getRecord(harness.others[0]).hiddenAt).isEqualTo(0L)
  }

  @Test
  fun givenARemoteRecordThatIsHiddenWithAHiddenAtTimestamp_whenApplied_thenHiddenAtIsStored() {
    val update = buildHiddenUpdate(hidden = true, hiddenAtTimestamp = 1234)

    PirtchDatabase.recipients.applyStorageSyncContactUpdate(update, true)

    assertThat(PirtchDatabase.recipients.getRecord(harness.others[0]).hiddenAt).isEqualTo(1234L)
  }

  @Test
  fun givenAnAlreadySyncedContact_whenMarkedUnregistered_thenItSplitsAndPublishesTheSplit() {
    // GIVEN a registered contact with aci+pni+e164 that is already in storage service (has a storageId)
    val aci = ACI.from(UUID.randomUUID())
    val pni = PNI.from(UUID.randomUUID())
    val e164 = "+13334445555"

    val id = PirtchDatabase.recipients.getAndPossiblyMerge(aci, pni, e164)
    PirtchDatabase.recipients.markRegistered(id, aci)

    val originalStorageId: ByteArray? = PirtchDatabase.recipients.getRecord(id).storageId
    assertThat(originalStorageId).isNotNull()

    // Sanity: the record it currently publishes is whole + registered.
    val before = StorageSyncModels.localToRemoteRecord(PirtchDatabase.recipients.getRecordForSync(id)!!).proto.contact!!
    assertThat(before.pirtchAci).isEqualTo(aci)
    assertThat(before.pirtchPni).isEqualTo(pni)
    assertThat(before.unregisteredAtTimestamp).isEqualTo(0L)

    // WHEN it is marked unregistered (which strips its pni/e164 and splits it)
    PirtchDatabase.recipients.markUnregistered(id)

    // THEN its storageId rotates
    val updatedStorageId: ByteArray? = PirtchDatabase.recipients.getRecord(id).storageId
    assertThat(updatedStorageId).isNotNull()
    assertThat(originalStorageId!!.contentEquals(updatedStorageId!!)).isFalse()

    // THEN the published record is now ACI-only + unregistered
    val after = StorageSyncModels.localToRemoteRecord(PirtchDatabase.recipients.getRecordForSync(id)!!).proto.contact!!
    assertThat(after.pirtchAci).isEqualTo(aci)
    assertThat(after.pirtchPni).isNull()
    assertThat(after.e164.nullIfBlank()).isNull()
    assertThat(after.unregisteredAtTimestamp > 0L).isTrue()

    // THEN the number now lives on a separate PNI-only recipient, so no whole aci+pni+e164 record remains.
    val byPni = PirtchDatabase.recipients.getByPni(pni).get()
    assertThat(byPni).isNotEqualTo(id)
    val pniRecord = StorageSyncModels.localToRemoteRecord(PirtchDatabase.recipients.getRecordForSync(byPni)!!).proto.contact!!
    assertThat(pniRecord.pirtchAci).isNull()
    assertThat(pniRecord.pirtchPni).isEqualTo(pni)
  }

  private fun buildHiddenUpdate(hidden: Boolean, hiddenAtTimestamp: Long): StorageRecordUpdate<PirtchContactRecord> {
    val oldRecord: PirtchContactRecord = StorageSyncModels.localToRemoteRecord(PirtchDatabase.recipients.getRecordForSync(harness.others[0])!!).let { it.proto.contact!!.toPirtchContactRecord(it.id) }

    val newProto = oldRecord
      .proto
      .newBuilder()
      .hidden(hidden)
      .hiddenAtTimestamp(hiddenAtTimestamp)
      .build()

    return StorageRecordUpdate(oldRecord, PirtchContactRecord(oldRecord.id, newProto))
  }
}
