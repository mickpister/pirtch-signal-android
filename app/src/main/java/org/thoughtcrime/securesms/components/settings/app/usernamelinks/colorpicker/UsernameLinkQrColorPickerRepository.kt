/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.usernamelinks.colorpicker

import kotlinx.coroutines.withContext
import org.pirtch.appsettings.usernamelinks.UsernameQrCodeColorScheme
import org.pirtch.core.ui.compose.QrCodeData
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.profiles.manage.UsernameRepository.toLink
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper

/**
 * Storage and QR generation behind [UsernameLinkQrColorPickerViewModel].
 */
object UsernameLinkQrColorPickerRepository {

  fun getUsername(): String = PirtchStore.account.username.orEmpty()

  fun getColorScheme(): UsernameQrCodeColorScheme = PirtchStore.misc.usernameQrCodeColorScheme

  /**
   * The QR code for the user's username link, or null if they don't have a link.
   */
  suspend fun getQrCodeData(): QrCodeData? {
    val usernameLink = PirtchStore.account.usernameLink ?: return null

    return withContext(PirtchDispatchers.Default) {
      QrCodeData.forData(usernameLink.toLink())
    }
  }

  /**
   * Saves the color and syncs it to the user's other devices.
   */
  suspend fun setColorScheme(colorScheme: UsernameQrCodeColorScheme) {
    PirtchStore.misc.usernameQrCodeColorScheme = colorScheme

    withContext(PirtchDispatchers.Default) {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
    }
  }
}
