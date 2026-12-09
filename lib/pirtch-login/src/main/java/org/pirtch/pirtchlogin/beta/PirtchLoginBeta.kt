/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.pirtchlogin.beta

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.pirtch.core.ui.compose.DayNightPreviews
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.theme.PirtchTheme
import org.pirtch.core.ui.fonts.PirtchSymbols
import org.pirtch.pirtchlogin.R
import org.pirtch.pirtchlogin.PirtchLoginTestTags

/**
 * Pill that marks Pirtch Login as an unfinished feature. Sits beside the title of every screen that is part of the
 * feature.
 */
@Composable
fun PirtchLoginBetaTag(modifier: Modifier = Modifier) {
  Text(
    text = stringResource(R.string.PirtchLoginBeta__beta),
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurface,
    modifier = modifier
      .testTag(PirtchLoginTestTags.BETA_TAG)
      .clip(CircleShape)
      .background(PirtchTheme.colors.colorSurface4)
      .padding(horizontal = 12.dp, vertical = 4.dp)
  )
}

/**
 * Longer form of [PirtchLoginBetaTag], for the places that have room to warn the user that the feature is still
 * changing underneath them.
 */
@Composable
fun PirtchLoginBetaDisclaimer(
  modifier: Modifier = Modifier,
  textAlign: TextAlign = TextAlign.Start
) {
  Text(
    text = PirtchSymbols.pirtchSymbolText(
      text = stringResource(R.string.PirtchLoginBeta__this_is_a_beta_feature_that_will_be_updated),
      glyphStart = PirtchSymbols.Glyph.INFO
    ),
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = textAlign,
    modifier = modifier.testTag(PirtchLoginTestTags.BETA_DISCLAIMER)
  )
}

@DayNightPreviews
@Composable
private fun PirtchLoginBetaPreview() {
  Previews.Preview {
    Column(
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier.padding(16.dp)
    ) {
      PirtchLoginBetaTag()

      PirtchLoginBetaDisclaimer()
    }
  }
}
