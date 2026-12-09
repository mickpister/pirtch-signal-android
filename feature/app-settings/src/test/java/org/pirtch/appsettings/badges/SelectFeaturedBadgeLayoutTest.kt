/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.appsettings.badges

import android.net.Uri
import org.junit.Test
import org.pirtch.core.models.badges.Badge
import org.pirtch.core.ui.PirtchLayoutStressTest

class SelectFeaturedBadgeLayoutTest : PirtchLayoutStressTest() {

  private val badges = listOf(
    badge(id = "star", name = "Pirtch Star"),
    badge(id = "planet", name = "Pirtch Planet"),
    badge(id = "heart", name = "Pirtch Heart"),
    badge(id = "rocket", name = "Pirtch Rocket"),
    badge(id = "sun", name = "Pirtch Sun")
  )

  private val ready = SelectFeaturedBadgeState(
    stage = SelectFeaturedBadgeState.Stage.READY,
    selectedBadge = badges[1],
    badges = badges
  )

  @Test
  fun `loading`() = assertPassesLayoutChecks {
    SelectFeaturedBadgeScreen(state = SelectFeaturedBadgeState(), onEvent = {})
  }

  @Test
  fun `populated`() = assertPassesLayoutChecks {
    SelectFeaturedBadgeScreen(state = ready, onEvent = {})
  }

  @Test
  fun `saving`() = assertPassesLayoutChecks {
    SelectFeaturedBadgeScreen(state = ready.copy(stage = SelectFeaturedBadgeState.Stage.SAVING), onEvent = {})
  }

  private fun badge(id: String, name: String): Badge {
    return Badge(
      id = id,
      category = Badge.Category.Donor,
      name = name,
      description = "",
      imageUrl = Uri.EMPTY,
      imageDensity = "xxxhdpi",
      expirationTimestamp = Long.MAX_VALUE,
      visible = true,
      duration = 0
    )
  }
}
