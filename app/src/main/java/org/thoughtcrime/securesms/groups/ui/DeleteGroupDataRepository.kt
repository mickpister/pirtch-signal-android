/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.groups.ui

import androidx.annotation.WorkerThread
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.RecipientTable
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.groups.GroupId

/**
 * Data lookups for the delete group data flows.
 */
object DeleteGroupDataRepository {

  /** Also warms the returned recipients in the cache so they can be listed without resolving one at a time. */
  @WorkerThread
  fun getMembersUnableToDeleteData(groupId: GroupId.V2): List<RecipientId> {
    if (RemoteConfig.groupDeleteDataSkipCapabilityCheck) {
      return emptyList()
    }

    val members = PirtchDatabase.groups.getMembersWithoutCapability(groupId, RecipientTable.Capabilities.ADMIN_REMOVE_AND_DELETE)
    AppDependencies.recipientCache.warm(members)
    return members
  }
}
