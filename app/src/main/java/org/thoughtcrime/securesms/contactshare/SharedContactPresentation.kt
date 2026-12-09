/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.contactshare

import androidx.annotation.WorkerThread
import org.pirtch.core.models.ServiceId.ACI
import org.pirtch.core.models.recipients.RecipientId
import org.thoughtcrime.securesms.database.model.GroupRecord
import org.thoughtcrime.securesms.recipients.Recipient
import org.whispersystems.pirtchservice.api.groupsv2.DecryptedGroupUtil

/** What a shared contact bubble needs to present itself. */
data class SharedContactPresentation(
  val isOnPirtch: Boolean,
  val recipientIds: List<RecipientId>,
  val canAddToGroup: Boolean = false
) {
  companion object {
    /** For a message that carries no card, so callers never have to null check. */
    @JvmField
    val EMPTY = SharedContactPresentation(isOnPirtch = false, recipientIds = emptyList())

    @JvmStatic
    @JvmOverloads
    @WorkerThread
    fun resolve(contact: Contact, groupRecord: GroupRecord? = null): SharedContactPresentation {
      val isOnPirtch = contact.isOnPirtch

      return SharedContactPresentation(
        isOnPirtch = isOnPirtch,
        recipientIds = ContactUtil.getExistingRecipients(contact),
        canAddToGroup = isOnPirtch && groupRecord != null && canAddToGroup(contact, groupRecord)
      )
    }

    @WorkerThread
    private fun canAddToGroup(contact: Contact, groupRecord: GroupRecord): Boolean {
      if (!groupRecord.isV2Group || !groupRecord.hasV2GroupProperties || !groupRecord.isActive) {
        return false
      }

      val self = Recipient.self()
      if (!groupRecord.membershipAdditionAccessControl.allows(groupRecord.memberLevel(self))) {
        return false
      }

      val aci: ACI = contact.pirtchAci ?: return false
      if (aci == self.aci.orElse(null)) {
        return false
      }

      val group = groupRecord.requireV2GroupProperties().decryptedGroup

      return !DecryptedGroupUtil.findMemberByAci(group.members, aci).isPresent &&
        !DecryptedGroupUtil.findPendingByServiceId(group.pendingMembers, aci).isPresent &&
        !DecryptedGroupUtil.findRequestingByAci(group.requestingMembers, aci).isPresent
    }
  }
}
