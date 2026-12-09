package org.thoughtcrime.securesms.service.webrtc

import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.recipients.RecipientId
import org.signal.ringrtc.CallManager
import org.thoughtcrime.securesms.groups.GroupId

data class GroupCallRingCheckInfo(
  val recipientId: RecipientId,
  val groupId: GroupId.V2,
  val ringId: Long,
  val ringerAci: ACI,
  val ringUpdate: CallManager.RingUpdate
)
