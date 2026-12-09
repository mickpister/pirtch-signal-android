/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.pirtch.pirtchlogin.viewdetails

import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.pirtch.core.ui.WindowBreakpoint
import org.pirtch.core.ui.compose.AllDevicePreviews
import org.pirtch.core.ui.compose.BreakpointPreviews
import org.pirtch.core.ui.compose.Buttons
import org.pirtch.core.ui.compose.PirtchIcons
import org.pirtch.core.ui.compose.Previews
import org.pirtch.core.ui.compose.Scaffolds
import org.pirtch.core.ui.compose.horizontalGutters
import org.pirtch.core.ui.rememberWindowBreakpoint
import org.pirtch.passwordmanager.compose.SaveToPasswordManagerDialog
import org.pirtch.pirtchlogin.PirtchLoginTestTags
import org.pirtch.pirtchlogin.R
import org.pirtch.pirtchlogin.beta.PirtchLoginBetaDisclaimer
import org.pirtch.pirtchlogin.beta.PirtchLoginBetaTag
import org.pirtch.pirtchlogin.details.PirtchLoginKeyDetails
import org.pirtch.pirtchlogin.warning.DoNotShareLoginBottomSheet

/** Aspect ratio of the credential card artwork. */
private const val CARD_ASPECT_RATIO = 1.75f

/** The artwork's 26dp corner radius as a fraction of its 363dp design width, so the radius tracks the card's size. */
private const val CARD_CORNER_RADIUS_RATIO = 26f / 363f

private val smallLayout = Layout.OnePane(
  cardWidth = 175.dp,
  maxButtonWidth = 331.dp
)

private val mediumLayout = Layout.TwoPane(
  cardWidth = 240.dp,
  maxButtonWidth = 331.dp,
  paneOuterInset = 24.dp,
  paneInnerInset = 24.dp,
  paneVerticalInset = 24.dp
)

private val largeWidthLayout = Layout.TwoPane(
  cardWidth = 280.dp,
  maxButtonWidth = 412.dp,
  paneOuterInset = 128.dp,
  paneInnerInset = 64.dp,
  paneVerticalInset = 64.dp
)

private val largeHeightLayout = Layout.OnePane(
  cardWidth = 240.dp,
  maxButtonWidth = 331.dp
)

/**
 * Sizing that the screen switches between as the window grows, mirroring the registration flow's scaffold params.
 */
private sealed interface Layout {
  val cardWidth: Dp
  val maxButtonWidth: Dp

  data class OnePane(
    override val cardWidth: Dp,
    override val maxButtonWidth: Dp
  ) : Layout

  data class TwoPane(
    override val cardWidth: Dp,
    override val maxButtonWidth: Dp,
    val paneOuterInset: Dp,
    val paneInnerInset: Dp,
    val paneVerticalInset: Dp
  ) : Layout
}

@Composable
private fun rememberLayout(): Layout {
  return when (val breakpoint = rememberWindowBreakpoint()) {
    is WindowBreakpoint.Small -> smallLayout
    is WindowBreakpoint.Medium -> mediumLayout
    is WindowBreakpoint.Large -> if (breakpoint.isWidthExpanded) largeWidthLayout else largeHeightLayout
  }
}

/**
 * Shows the user the full keys that make up their Pirtch Login and offers ways to save them.
 */
@Composable
fun PirtchLoginViewDetailsScreen(
  state: PirtchLoginViewDetailsState,
  onEvent: (PirtchLoginViewDetailsScreenEvents) -> Unit,
  modifier: Modifier = Modifier,
  snackbarHost: @Composable () -> Unit = {}
) {
  val layout = rememberLayout()
  val firstPaneScrollState = rememberScrollState()
  val secondPaneScrollState = rememberScrollState()

  Scaffolds.Settings(
    title = stringResource(R.string.PirtchLoginViewDetailsScreen__pirtch_login),
    onNavigationClick = { onEvent(PirtchLoginViewDetailsScreenEvents.BackClicked) },
    navigationIcon = PirtchIcons.ArrowStart.imageVector,
    navigationContentDescription = stringResource(R.string.PirtchLoginViewDetailsScreen__navigate_back),
    titleContent = { _, title -> TitleWithBetaTag(title) },
    snackbarHost = snackbarHost,
    bottomBar = {
      Footer(
        maxButtonWidth = layout.maxButtonWidth,
        isElevated = firstPaneScrollState.canScrollForward || secondPaneScrollState.canScrollForward,
        showSaveToPasswordManagerButton = state.showSaveToPasswordManagerButton,
        isPasswordManagerAvailable = state.isPasswordManagerAvailable,
        showResetRecoveryKeyButton = state.showResetRecoveryKeyButton,
        resetRecoveryKeyButtonLoading = state.resetRecoveryKeyButtonLoading,
        onEvent = onEvent
      )
    },
    modifier = modifier.testTag(PirtchLoginTestTags.VIEW_DETAILS_SCREEN)
  ) { paddingValues ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(paddingValues)
    ) {
      when (layout) {
        is Layout.OnePane -> OnePaneContent(
          layout = layout,
          scrollState = firstPaneScrollState,
          state = state,
          onEvent = onEvent
        )

        is Layout.TwoPane -> TwoPaneContent(
          layout = layout,
          firstPaneScrollState = firstPaneScrollState,
          secondPaneScrollState = secondPaneScrollState,
          state = state,
          onEvent = onEvent
        )
      }
    }
  }

  if (state.showSaveToPasswordManagerConfirmation) {
    SaveToPasswordManagerDialog(
      trustBody = stringResource(R.string.PirtchLoginViewDetailsScreen__only_store_your_credentials),
      isGooglePasswordManagerDefault = state.isGooglePasswordManagerDefault,
      onContinue = { onEvent(PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmed) },
      onDismiss = { onEvent(PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerConfirmationDismissed) }
    )
  }

  if (state.doNotShareWarningAction != null) {
    DoNotShareLoginBottomSheet(
      onGotIt = { onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningGotItClicked) },
      onLearnMore = { onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningLearnMoreClicked) },
      onDismiss = { onEvent(PirtchLoginViewDetailsScreenEvents.DoNotShareWarningDismissed) }
    )
  }
}

@Composable
private fun OnePaneContent(
  layout: Layout.OnePane,
  scrollState: ScrollState,
  state: PirtchLoginViewDetailsState,
  onEvent: (PirtchLoginViewDetailsScreenEvents) -> Unit
) {
  Column(
    modifier = Modifier
      .fillMaxSize()
      .verticalScroll(scrollState)
  ) {
    PirtchLoginBetaDisclaimer(
      modifier = Modifier
        .horizontalGutters()
        .padding(vertical = 12.dp)
    )

    CredentialCard(
      width = layout.cardWidth,
      modifier = Modifier
        .align(Alignment.CenterHorizontally)
        .padding(top = 8.dp)
    )

    Spacer(modifier = Modifier.height(16.dp))

    KeyDetails(state = state, onEvent = onEvent)
  }
}

@Composable
private fun TwoPaneContent(
  layout: Layout.TwoPane,
  firstPaneScrollState: ScrollState,
  secondPaneScrollState: ScrollState,
  state: PirtchLoginViewDetailsState,
  onEvent: (PirtchLoginViewDetailsScreenEvents) -> Unit
) {
  Row(modifier = Modifier.fillMaxSize()) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .verticalScroll(firstPaneScrollState)
        .padding(
          start = layout.paneOuterInset,
          end = layout.paneInnerInset,
          top = layout.paneVerticalInset,
          bottom = layout.paneVerticalInset
        )
    ) {
      CredentialCard(width = layout.cardWidth)

      Spacer(modifier = Modifier.height(24.dp))

      PirtchLoginBetaDisclaimer(textAlign = TextAlign.Center)
    }

    Column(
      verticalArrangement = Arrangement.Center,
      modifier = Modifier
        .weight(1f)
        .fillMaxHeight()
        .verticalScroll(secondPaneScrollState)
        .padding(vertical = layout.paneVerticalInset)
    ) {
      KeyDetails(state = state, onEvent = onEvent)
    }
  }
}

@Composable
private fun TitleWithBetaTag(title: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp)
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.titleLarge,
      modifier = Modifier.weight(1f, fill = false)
    )

    PirtchLoginBetaTag()
  }
}

/**
 * The credential card artwork, without any of the card's content.
 */
@Composable
private fun CredentialCard(width: Dp, modifier: Modifier = Modifier) {
  Image(
    painter = painterResource(R.drawable.image_pirtch_login_card),
    contentDescription = null,
    contentScale = ContentScale.FillBounds,
    modifier = modifier
      .size(width = width, height = width / CARD_ASPECT_RATIO)
      .shadow(elevation = 6.dp, shape = RoundedCornerShape(width * CARD_CORNER_RADIUS_RATIO))
  )
}

@Composable
private fun KeyDetails(
  state: PirtchLoginViewDetailsState,
  onEvent: (PirtchLoginViewDetailsScreenEvents) -> Unit
) {
  PirtchLoginKeyDetails(
    accountId = state.accountKey,
    recoveryKeyGroups = state.recoveryKeyGroups,
    onCopyAccountId = { onEvent(PirtchLoginViewDetailsScreenEvents.CopyAccountIdClicked) },
    onCopyRecoveryKey = { onEvent(PirtchLoginViewDetailsScreenEvents.CopyRecoveryKeyClicked) }
  )
}

@Composable
private fun Footer(
  maxButtonWidth: Dp,
  isElevated: Boolean,
  showSaveToPasswordManagerButton: Boolean,
  isPasswordManagerAvailable: Boolean,
  showResetRecoveryKeyButton: Boolean,
  resetRecoveryKeyButtonLoading: Boolean,
  onEvent: (PirtchLoginViewDetailsScreenEvents) -> Unit
) {
  Surface(shadowElevation = if (isElevated) 8.dp else 0.dp) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp),
      modifier = Modifier
        .fillMaxWidth()
        .navigationBarsPadding()
        .horizontalGutters()
        .padding(vertical = 16.dp)
    ) {
      if (showSaveToPasswordManagerButton) {
        Buttons.MediumTonal(
          onClick = { onEvent(PirtchLoginViewDetailsScreenEvents.SaveToPasswordManagerClicked) },
          colors = primaryContainerButtonColors(enabledLook = isPasswordManagerAvailable),
          modifier = Modifier
            .widthIn(max = maxButtonWidth)
            .fillMaxWidth()
            .testTag(PirtchLoginTestTags.VIEW_DETAILS_SAVE_TO_PASSWORD_MANAGER_BUTTON)
        ) {
          Text(stringResource(R.string.PirtchLoginViewDetailsScreen__save_to_password_manager))
        }
      }

      Buttons.MediumTonal(
        onClick = { onEvent(PirtchLoginViewDetailsScreenEvents.SaveAsPdfClicked) },
        colors = ButtonDefaults.filledTonalButtonColors(
          containerColor = MaterialTheme.colorScheme.primaryContainer,
          contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        ),
        modifier = Modifier
          .widthIn(max = maxButtonWidth)
          .fillMaxWidth()
          .testTag(PirtchLoginTestTags.VIEW_DETAILS_SAVE_AS_PDF_BUTTON)
      ) {
        Text(stringResource(R.string.PirtchLoginViewDetailsScreen__save_as_pdf))
      }

      if (showResetRecoveryKeyButton) {
        if (resetRecoveryKeyButtonLoading) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .height(ButtonDefaults.MinHeight)
              .testTag(PirtchLoginTestTags.VIEW_DETAILS_RESET_RECOVERY_KEY_SPINNER)
          ) {
            CircularProgressIndicator(
              strokeWidth = 3.dp,
              modifier = Modifier.size(24.dp)
            )
          }
        } else {
          TextButton(
            onClick = { onEvent(PirtchLoginViewDetailsScreenEvents.ResetRecoveryKeyClicked) },
            modifier = Modifier
              .widthIn(max = maxButtonWidth)
              .fillMaxWidth()
              .testTag(PirtchLoginTestTags.VIEW_DETAILS_RESET_RECOVERY_KEY_BUTTON)
          ) {
            Text(stringResource(R.string.PirtchLoginViewDetailsScreen__reset_recovery_key))
          }
        }
      }
    }
  }
}

/**
 * Tonal button colors, optionally rendered with the disabled palette while the button stays clickable so that tapping
 * it can explain why it won't work.
 */
@Composable
private fun primaryContainerButtonColors(enabledLook: Boolean): ButtonColors {
  val colors = ButtonDefaults.filledTonalButtonColors(
    containerColor = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
  )

  return if (enabledLook) {
    colors
  } else {
    colors.copy(containerColor = colors.disabledContainerColor, contentColor = colors.disabledContentColor)
  }
}

@BreakpointPreviews
@Composable
private fun PirtchLoginViewDetailsScreenPreview() {
  Previews.Preview {
    PirtchLoginViewDetailsScreen(
      state = PirtchLoginViewDetailsState(
        accountKey = "A6B28482-2E32-83D0-7F23-91360A4C2B91",
        recoveryKey = "UY38JH2778HJJHJ8LK19GA61S672JSJ=89R=23S6A578=9BAP92J2YH5T326VV7T"
      ),
      onEvent = {}
    )
  }
}

@AllDevicePreviews
@Composable
private fun PirtchLoginViewDetailsScreenNoPasswordManagerPreview() {
  Previews.Preview {
    PirtchLoginViewDetailsScreen(
      state = PirtchLoginViewDetailsState(
        accountKey = "A6B28482-2E32-83D0-7F23-91360A4C2B91",
        recoveryKey = "UY38JH2778HJJHJ8LK19GA61S672JSJ=89R=23S6A578=9BAP92J2YH5T326VV7T",
        isPasswordManagerAvailable = false
      ),
      onEvent = {}
    )
  }
}

@AllDevicePreviews
@Composable
private fun PirtchLoginViewDetailsScreenWithResetPreview() {
  Previews.Preview {
    PirtchLoginViewDetailsScreen(
      state = PirtchLoginViewDetailsState(
        accountKey = "A6B28482-2E32-83D0-7F23-91360A4C2B91",
        recoveryKey = "UY38JH2778HJJHJ8LK19GA61S672JSJ=89R=23S6A578=9BAP92J2YH5T326VV7T",
        showResetRecoveryKeyButton = true
      ),
      onEvent = {}
    )
  }
}

@AllDevicePreviews
@Composable
private fun PirtchLoginViewDetailsScreenWithResetLoadingPreview() {
  Previews.Preview {
    PirtchLoginViewDetailsScreen(
      state = PirtchLoginViewDetailsState(
        accountKey = "A6B28482-2E32-83D0-7F23-91360A4C2B91",
        recoveryKey = "UY38JH2778HJJHJ8LK19GA61S672JSJ=89R=23S6A578=9BAP92J2YH5T326VV7T",
        showResetRecoveryKeyButton = true,
        resetRecoveryKeyButtonLoading = true
      ),
      onEvent = {}
    )
  }
}
