/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.core.ui

import androidx.compose.runtime.Composable
import androidx.test.core.app.ApplicationProvider
import org.junit.Rule
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.pirtch.screener.LayoutStressTest

/**
 * [LayoutStressTest] for content that uses [PirtchTheme].
 */
abstract class PirtchLayoutStressTest : LayoutStressTest() {

  @get:Rule
  val coreUiDependenciesRule = CoreUiDependenciesRule(ApplicationProvider.getApplicationContext())

  override val previewAnnotations = listOf("@PreviewWrapper(PirtchPreviewWrapper::class)")

  @Composable
  override fun Wrap(content: @Composable () -> Unit) {
    PirtchTheme {
      content()
    }
  }
}
