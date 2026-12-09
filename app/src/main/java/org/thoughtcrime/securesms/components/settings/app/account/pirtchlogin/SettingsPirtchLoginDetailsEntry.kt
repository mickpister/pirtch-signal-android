/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.components.settings.app.account.pirtchlogin

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import org.pirtch.appsettings.routes.AppSettingsNavigationEvent
import org.pirtch.core.ui.compose.CollectActions
import org.pirtch.core.ui.compose.Snackbars
import org.pirtch.core.ui.navigation.ResultEffect
import org.pirtch.core.util.Result
import org.pirtch.core.util.Util
import org.pirtch.passwordmanager.PirtchCredentialManager
import org.pirtch.pirtchlogin.pdf.PirtchLoginPdfRenderer
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreen
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.backup.v2.ui.subscription.DownloadMediaDialog
import org.thoughtcrime.securesms.backup.v2.ui.subscription.KeyLimitExceededDialog
import org.thoughtcrime.securesms.components.TemporaryScreenshotSecurity
import org.thoughtcrime.securesms.components.settings.app.backups.remote.BackupKeyRotated
import org.thoughtcrime.securesms.util.CommunicationActions
import org.pirtch.pirtchlogin.R as PirtchLoginR

/**
 * The account and recovery keys that make up the user's Pirtch Login, as reached from account settings, wired to the
 * password manager, PDF export and recovery key reset. A finished reset comes back as a [BackupKeyRotated] result.
 */
@Composable
fun SettingsPirtchLoginDetailsEntry(parentEventEmitter: (AppSettingsNavigationEvent) -> Unit) {
  val context = LocalContext.current
  val activity = requireNotNull(LocalActivity.current)
  val scope = rememberCoroutineScope()
  val supportUrl = stringResource(R.string.recovery_key_phishing_support_url)
  val viewModel: SettingsPirtchLoginDetailsViewModel = viewModel {
    SettingsPirtchLoginDetailsViewModel(
      parentEventEmitter = parentEventEmitter,
      showResetRecoveryKeyButton = true,
      isPasswordManagerAvailable = PirtchCredentialManager.isSupported(context),
      isGooglePasswordManagerDefault = PirtchCredentialManager.isGooglePasswordManagerDefault(context)
    )
  }
  val state by viewModel.state.collectAsStateWithLifecycle()
  val resetRecoveryKeyState by viewModel.resetRecoveryKeyState.collectAsStateWithLifecycle()
  val snackbar by viewModel.snackbar.collectAsStateWithLifecycle()

  TemporaryScreenshotSecurity.bind()

  ResultEffect<BackupKeyRotated> {
    viewModel.onEvent(SettingsPirtchLoginDetailsEvent.RecoveryKeyRotated)
  }

  val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
    if (uri != null) {
      val appContext = context.applicationContext
      scope.launch {
        val result = PirtchLoginPdfRenderer.renderTo(appContext, uri, viewModel.state.value.accountKey, viewModel.state.value.recoveryKeyGroups)
        if (result is Result.Failure) {
          viewModel.onEvent(SettingsPirtchLoginDetailsEvent.SaveAsPdfFailed(result.failure.userMessageRes))
        }
      }
    }
  }

  CollectActions(viewModel.actions) { action ->
    when (action) {
      PirtchLoginViewDetailsAction.LaunchSaveToPasswordManager -> scope.launch {
        PirtchCredentialManager.saveCredential(
          activityContext = activity,
          username = viewModel.state.value.accountKey,
          password = viewModel.state.value.recoveryKey
        )
      }
      PirtchLoginViewDetailsAction.LaunchSaveAsPdf -> savePdfLauncher.launch(PirtchLoginPdfRenderer.suggestedFileName(context))
      PirtchLoginViewDetailsAction.OpenDoNotShareLearnMoreArticle -> CommunicationActions.openBrowserLink(context, supportUrl)
      is PirtchLoginViewDetailsAction.CopyTextToClipboard -> Util.copyToClipboardSensitive(context, action.text)
      PirtchLoginViewDetailsAction.NavigateBack,
      PirtchLoginViewDetailsAction.ShowNoPasswordManagerAvailable -> error("Handled by the view model, never sent as an action: $action")
    }
  }

  PirtchLoginViewDetailsScreen(
    state = state,
    onEvent = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.Screen(it)) },
    snackbarHost = {
      Snackbars.Host(
        message = snackbar.message(),
        onDismissed = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.SnackbarDismissed) },
        duration = Snackbars.Duration.LONG
      )
    }
  )

  when (resetRecoveryKeyState.dialog) {
    ResetRecoveryKeyState.Dialog.NONE -> Unit

    ResetRecoveryKeyState.Dialog.CONFIRMATION -> {
      ResetRecoveryKeyBottomSheet(
        onContinueClick = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyConfirmed) },
        onDismissRequest = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyDismissed) }
      )
    }

    ResetRecoveryKeyState.Dialog.DOWNLOAD_MEDIA -> {
      DownloadMediaDialog(
        onTurnOffAndDownloadClick = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.TurnOffOptimizedStorageClicked) },
        onCancelClick = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyDismissed) }
      )
    }

    ResetRecoveryKeyState.Dialog.KEY_LIMIT_REACHED -> {
      KeyLimitExceededDialog(
        areBackupsEnabled = resetRecoveryKeyState.areBackupsEnabled,
        onClick = { viewModel.onEvent(SettingsPirtchLoginDetailsEvent.ResetRecoveryKeyDismissed) }
      )
    }
  }
}

@Composable
private fun SettingsPirtchLoginDetailsSnackbar.message(): String? {
  return when (this) {
    SettingsPirtchLoginDetailsSnackbar.None -> null
    SettingsPirtchLoginDetailsSnackbar.NoPasswordManagerAvailable -> stringResource(PirtchLoginR.string.PirtchLoginViewDetailsScreen__no_password_manager_available)
    is SettingsPirtchLoginDetailsSnackbar.SaveAsPdfFailed -> stringResource(messageRes)
  }
}
