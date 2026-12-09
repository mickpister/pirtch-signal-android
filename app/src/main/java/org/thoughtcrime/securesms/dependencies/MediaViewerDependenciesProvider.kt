/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.dependencies

import androidx.media3.exoplayer.ExoPlayer
import org.pirtch.mediaviewer.MediaViewerDependencies
import org.pirtch.video.exo.ExoPlayerPool

object MediaViewerDependenciesProvider : MediaViewerDependencies.Provider {
  override fun provideExoPlayerPool(): ExoPlayerPool<ExoPlayer> = AppDependencies.exoPlayerPool
}
