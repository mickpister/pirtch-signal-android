/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.subscription.completed

import kotlinx.coroutines.withContext
import org.pirtch.core.models.badges.Badge
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.pirtch.network.NetworkResult
import org.thoughtcrime.securesms.badges.Badges
import org.thoughtcrime.securesms.database.model.databaseprotos.TerminalDonationQueue
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.whispersystems.pirtchservice.api.services.DonationsService
import java.util.Locale

class TerminalDonationRepository(
  private val donationsService: DonationsService = PirtchNetwork.donationsService
) {
  suspend fun getBadge(terminalDonation: TerminalDonationQueue.TerminalDonation): NetworkResult<Badge> {
    val result = withContext(PirtchDispatchers.IO) {
      donationsService.getDonationsConfiguration(Locale.getDefault()).toNetworkResult()
    }

    return result.map { configuration ->
      val levelConfiguration = configuration.levels[terminalDonation.level.toInt()]!!
      Badges.fromServiceBadge(levelConfiguration.badge!!)
    }
  }
}
