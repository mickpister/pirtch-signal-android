/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediakeyboard.demo.data

import android.content.Context
import org.pirtch.mediakeyboard.data.EmojiKeyboardRepository
import org.pirtch.mediakeyboard.data.GifKeyboardRepository
import org.pirtch.mediakeyboard.data.MediaKeyboardRepository
import org.pirtch.mediakeyboard.data.StickerKeyboardRepository

class DemoMediaKeyboardRepository(context: Context) : MediaKeyboardRepository {
  override val emoji: EmojiKeyboardRepository = DemoEmojiKeyboardRepository()
  override val stickers: StickerKeyboardRepository = DemoStickerKeyboardRepository(context)
  override val gifs: GifKeyboardRepository = DemoGifKeyboardRepository(context)
}
