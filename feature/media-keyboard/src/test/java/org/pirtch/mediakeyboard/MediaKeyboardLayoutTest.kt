/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.mediakeyboard

import androidx.compose.runtime.CompositionLocalProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.pirtch.core.ui.PirtchLayoutStressTest
import org.pirtch.core.ui.compose.keyboard.KeyboardSheetController
import org.pirtch.core.ui.compose.keyboard.LocalKeyboardSheetController
import org.pirtch.core.util.Result
import org.pirtch.mediakeyboard.data.EmojiCategoryPage
import org.pirtch.mediakeyboard.data.EmojiKeyboardCategory
import org.pirtch.mediakeyboard.data.EmojiKeyboardRepository
import org.pirtch.mediakeyboard.data.GifFetchError
import org.pirtch.mediakeyboard.data.GifKeyboardRepository
import org.pirtch.mediakeyboard.data.GifPage
import org.pirtch.mediakeyboard.data.KeyboardEmoji
import org.pirtch.mediakeyboard.data.KeyboardStickerPack
import org.pirtch.mediakeyboard.data.MediaKeyboardRepository
import org.pirtch.mediakeyboard.data.StickerKeyboardRepository
import org.pirtch.remoteconfig.FakeRemoteConfigDependencies
import org.pirtch.remoteconfig.RemoteConfig

class MediaKeyboardLayoutTest : PirtchLayoutStressTest() {

  @Before
  fun setUp() {
    RemoteConfig.initDependencies(FakeRemoteConfigDependencies())
    mockkObject(RemoteConfig)
    every { RemoteConfig.gifSearchAvailable } returns true
    every { RemoteConfig.internalUser } returns false
  }

  @After
  fun tearDown() {
    unmockkObject(RemoteConfig)
  }

  @Test
  fun `emoji tab`() = assertPassesLayoutChecks { Keyboard(MediaKeyboardTab.EMOJI) }

  @Test
  fun `sticker tab`() = assertPassesLayoutChecks { Keyboard(MediaKeyboardTab.STICKER) }

  @Test
  fun `gif tab`() = assertPassesLayoutChecks { Keyboard(MediaKeyboardTab.GIF) }

  @androidx.compose.runtime.Composable
  private fun Keyboard(tab: MediaKeyboardTab) {
    CompositionLocalProvider(LocalKeyboardSheetController provides KeyboardSheetController()) {
      MediaKeyboard(repository = FakeRepository, onAction = {}, initialTab = tab)
    }
  }

  private object FakeRepository : MediaKeyboardRepository {
    override val emoji = object : EmojiKeyboardRepository {
      override suspend fun getEmojiPages() = EmojiKeyboardCategory.entries.map { category ->
        EmojiCategoryPage(category = category, emoji = List(40) { KeyboardEmoji("😀") })
      }

      override suspend fun getRecentEmoji() = emptyList<KeyboardEmoji>()
      override suspend fun search(query: String) = emptyList<KeyboardEmoji>()
      override suspend fun getPreferredVariations() = emptyMap<String, String>()
      override fun setPreferredVariation(canonical: String, variation: String) = Unit
      override suspend fun onEmojiUsed(emoji: String) = Unit
    }

    override val stickers = object : StickerKeyboardRepository {
      override val allowStickerAnimation = false
      override fun observeStickerPacks(): Flow<List<KeyboardStickerPack>> = flowOf(emptyList())
    }

    override val gifs = object : GifKeyboardRepository {
      override suspend fun getGifs(query: String, offset: Int, limit: Int): Result<GifPage, GifFetchError> {
        return Result.success(GifPage(gifs = emptyList(), hasMore = false))
      }
    }
  }
}
