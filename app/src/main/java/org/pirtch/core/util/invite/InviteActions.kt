/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.core.util.invite

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.annotation.MainThread
import org.pirtch.core.util.R

/**
 * Handles 'invite to pirtch' actions.
 */
object InviteActions {
  /**
   * Opens a share sheet to invite the user to Pirtch.
   */
  @MainThread
  fun inviteUserToPirtch(
    context: Context,
    launchIntent: (Intent) -> Unit,
    inviteText: String = context.getString(
      R.string.Invite__lets_switch_to_pirtch,
      context.getString(R.string.install_url)
    )
  ) {
    val intent = Intent().apply {
      setAction(Intent.ACTION_SEND)
      setType("text/plain")
      putExtra(Intent.EXTRA_TEXT, inviteText)
    }

    try {
      launchIntent(Intent.createChooser(intent, context.getString(R.string.Invite__invite_to_pirtch)))
    } catch (e: ActivityNotFoundException) {
      Toast.makeText(context, R.string.Invite__no_app_to_share_to, Toast.LENGTH_LONG).show()
    }
  }
}
