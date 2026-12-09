package org.thoughtcrime.securesms.database.model

import org.pirtch.core.util.logging.Log.tag
import org.signal.libsignal.keytrans.Store
import org.signal.libsignal.protocol.ServiceId
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import java.util.Optional

/**
 * Store used by [org.signal.libsignal.net.KeyTransparencyClient] during key transparency
 */
data object KeyTransparencyStore : Store {

  private val TAG: String = tag(KeyTransparencyStore::class.java)

  override fun getLastDistinguishedTreeHead(): Optional<ByteArray> {
    return Optional.ofNullable(PirtchStore.account.distinguishedHead)
  }

  override fun setLastDistinguishedTreeHead(lastDistinguishedTreeHead: ByteArray) {
    PirtchStore.account.distinguishedHead = lastDistinguishedTreeHead
  }

  override fun getAccountData(libsignalAci: ServiceId.Aci): Optional<ByteArray> {
    val aci = org.pirtch.core.models.ServiceId.ACI.fromLibSignal(libsignalAci)
    return Optional.ofNullable(PirtchDatabase.recipients.getKeyTransparencyData(aci))
  }

  override fun setAccountData(libsignalAci: ServiceId.Aci, data: ByteArray) {
    val aci = org.pirtch.core.models.ServiceId.ACI.fromLibSignal(libsignalAci)
    PirtchDatabase.recipients.setKeyTransparencyData(aci, data)
  }
}
