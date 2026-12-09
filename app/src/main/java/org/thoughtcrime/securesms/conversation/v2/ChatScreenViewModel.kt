/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.conversation.v2

import androidx.lifecycle.ViewModel
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.keyvalue.PirtchStore

/** Remembers how tall the system keyboard is across runs. The scaffold measures it but does not persist it. */
class ChatScreenViewModel : ViewModel() {

  companion object {
    private val TAG = Log.tag(ChatScreenViewModel::class.java)
  }

  /**
   * @param isLandscape Which stored height to read.
   * @param minimumPx Floor, used when nothing usable has been persisted.
   */
  fun getStoredKeyboardHeight(isLandscape: Boolean, minimumPx: Int): Int {
    val stored = if (isLandscape) PirtchStore.misc.keyboardLandscapeHeight else PirtchStore.misc.keyboardPortraitHeight
    if (stored <= minimumPx) {
      Log.w(TAG, "Saved keyboard height ($stored) is too low, using default size ($minimumPx)")
    }
    return maxOf(stored, minimumPx)
  }

  fun setKeyboardHeight(isLandscape: Boolean, heightPx: Int) {
    if (isLandscape) {
      PirtchStore.misc.keyboardLandscapeHeight = heightPx
    } else {
      PirtchStore.misc.keyboardPortraitHeight = heightPx
    }
  }
}
