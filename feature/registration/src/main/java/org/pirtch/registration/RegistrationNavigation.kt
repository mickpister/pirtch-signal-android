/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

@file:OptIn(ExperimentalPermissionsApi::class)

package org.pirtch.registration

import android.content.Context
import android.os.Parcelable
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.MultiplePermissionsState
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.rememberPermissionState
import com.google.android.gms.common.GoogleApiAvailability
import kotlinx.coroutines.launch
import kotlinx.parcelize.Parcelize
import kotlinx.parcelize.TypeParceler
import kotlinx.serialization.Serializable
import org.pirtch.core.models.AccountEntropyPool
import org.pirtch.core.ui.compose.CollectActions
import org.pirtch.core.ui.navigation.ResultEffect
import org.pirtch.core.ui.navigation.ResultEventBus
import org.pirtch.core.ui.navigation.TransitionSpecs
import org.pirtch.core.util.LinkActions
import org.pirtch.core.util.LinkActions.OpenUrlError
import org.pirtch.core.util.PlayStoreUtil
import org.pirtch.core.util.Result
import org.pirtch.core.util.Util
import org.pirtch.core.util.billing.OneTimePurchaseResult
import org.pirtch.core.util.censor
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.serialization.AccountEntropyPoolSerializer
import org.pirtch.network.api.RegistrationApiV2.SessionMetadata
import org.pirtch.network.api.RegistrationApiV2.SvrCredentials
import org.pirtch.passwordmanager.PasskeyAssertionResult
import org.pirtch.passwordmanager.PirtchCredentialManager
import org.pirtch.passwordmanager.PirtchPasskeyManager
import org.pirtch.registration.screens.accountlocked.AccountLockedScreen
import org.pirtch.registration.screens.accountlocked.AccountLockedScreenEvents
import org.pirtch.registration.screens.accountlocked.AccountLockedState
import org.pirtch.registration.screens.addusername.AddUsernameScreen
import org.pirtch.registration.screens.addusername.AddUsernameScreenActions
import org.pirtch.registration.screens.addusername.AddUsernameViewModel
import org.pirtch.registration.screens.aepentry.EnterAepForLocalBackupResult
import org.pirtch.registration.screens.aepentry.EnterAepForLocalBackupViewModel
import org.pirtch.registration.screens.aepentry.EnterAepForRemoteBackupPostRegistrationViewModel
import org.pirtch.registration.screens.aepentry.EnterAepForRemoteBackupPreRegistrationViewModel
import org.pirtch.registration.screens.aepentry.EnterAepForRemoteBackupResult
import org.pirtch.registration.screens.aepentry.EnterAepScreen
import org.pirtch.registration.screens.aepentry.EnterAepScreenActions
import org.pirtch.registration.screens.allownotifications.AllowNotificationsScreen
import org.pirtch.registration.screens.captcha.CaptchaScreen
import org.pirtch.registration.screens.captcha.CaptchaScreenEvents
import org.pirtch.registration.screens.captcha.CaptchaState
import org.pirtch.registration.screens.countrycode.Country
import org.pirtch.registration.screens.countrycode.CountryCodePickerRepository
import org.pirtch.registration.screens.countrycode.CountryCodePickerScreen
import org.pirtch.registration.screens.countrycode.CountryCodePickerViewModel
import org.pirtch.registration.screens.devicetransfer.complete.DeviceTransferCompleteScreen
import org.pirtch.registration.screens.devicetransfer.complete.DeviceTransferCompleteViewModel
import org.pirtch.registration.screens.devicetransfer.instructions.DeviceTransferInstructionsScreen
import org.pirtch.registration.screens.devicetransfer.instructions.DeviceTransferInstructionsViewModel
import org.pirtch.registration.screens.devicetransfer.progress.DeviceTransferProgressScreen
import org.pirtch.registration.screens.devicetransfer.progress.DeviceTransferProgressViewModel
import org.pirtch.registration.screens.devicetransfer.setup.DeviceTransferSetupScreen
import org.pirtch.registration.screens.devicetransfer.setup.DeviceTransferSetupViewModel
import org.pirtch.registration.screens.linkaccount.LinkAccountScreen
import org.pirtch.registration.screens.linkaccount.LinkAccountScreenAction
import org.pirtch.registration.screens.linkaccount.LinkAccountViewModel
import org.pirtch.registration.screens.localbackuprestore.EnterLocalBackupV1PassphaseScreen
import org.pirtch.registration.screens.localbackuprestore.LocalBackupRestoreEvents
import org.pirtch.registration.screens.localbackuprestore.LocalBackupRestoreResult
import org.pirtch.registration.screens.localbackuprestore.LocalBackupRestoreScreen
import org.pirtch.registration.screens.localbackuprestore.LocalBackupRestoreViewModel
import org.pirtch.registration.screens.messagesync.MessageSyncScreen
import org.pirtch.registration.screens.messagesync.MessageSyncScreenAction
import org.pirtch.registration.screens.messagesync.MessageSyncViewModel
import org.pirtch.registration.screens.passkeyverification.PasskeyVerificationAction
import org.pirtch.registration.screens.passkeyverification.PasskeyVerificationScreen
import org.pirtch.registration.screens.passkeyverification.PasskeyVerificationScreenEvents
import org.pirtch.registration.screens.passkeyverification.PasskeyVerificationViewModel
import org.pirtch.registration.screens.permissions.PermissionsScreen
import org.pirtch.registration.screens.phonenumber.PhoneNumberEntryScreenEvents
import org.pirtch.registration.screens.phonenumber.PhoneNumberEntryViewModel
import org.pirtch.registration.screens.phonenumber.PhoneNumberScreen
import org.pirtch.registration.screens.pincreation.PinCreationScreen
import org.pirtch.registration.screens.pincreation.PinCreationScreenActions
import org.pirtch.registration.screens.pincreation.PinCreationViewModel
import org.pirtch.registration.screens.pinentry.PinEntryForRegistrationLockViewModel
import org.pirtch.registration.screens.pinentry.PinEntryForSmsBypassViewModel
import org.pirtch.registration.screens.pinentry.PinEntryForSvrRestoreViewModel
import org.pirtch.registration.screens.pinentry.PinEntryScreen
import org.pirtch.registration.screens.quickrestore.QuickRestoreQrScreen
import org.pirtch.registration.screens.quickrestore.QuickRestoreQrViewModel
import org.pirtch.registration.screens.remotebackuprestore.RemoteBackupRestoreViewModel
import org.pirtch.registration.screens.remotebackuprestore.RemoteRestoreScreen
import org.pirtch.registration.screens.restoreselection.ArchiveRestoreOption
import org.pirtch.registration.screens.restoreselection.ArchiveRestoreSelectionScreen
import org.pirtch.registration.screens.restoreselection.ArchiveRestoreSelectionViewModel
import org.pirtch.registration.screens.restoreselection.RegisteredState
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryScreen
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryScreenActions
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryScreenEvents
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginCredentialEntryViewModel
import org.pirtch.registration.screens.pirtchlogincredentials.PirtchLoginManualSaveConfirmationViewModel
import org.pirtch.registration.screens.pirtchlogindetails.RegistrationPirtchLoginDetailsAction
import org.pirtch.registration.screens.pirtchlogindetails.RegistrationPirtchLoginDetailsViewModel
import org.pirtch.registration.screens.pirtchlogininfo.PirtchLoginInfoScreen
import org.pirtch.registration.screens.pirtchlogininfo.PirtchLoginInfoScreenActions
import org.pirtch.registration.screens.pirtchlogininfo.PirtchLoginInfoScreenEvents
import org.pirtch.registration.screens.pirtchlogininfo.PirtchLoginInfoViewModel
import org.pirtch.registration.screens.pirtchloginmanualsave.PirtchLoginViewDetailsForManualSaveScreen
import org.pirtch.registration.screens.pirtchloginmanualsave.PirtchLoginViewDetailsForManualSaveScreenActions
import org.pirtch.registration.screens.pirtchloginmanualsave.PirtchLoginViewDetailsForManualSaveViewModel
import org.pirtch.registration.screens.pirtchloginpayment.PirtchLoginPaymentScreen
import org.pirtch.registration.screens.pirtchloginpayment.PirtchLoginPaymentScreenActions
import org.pirtch.registration.screens.pirtchloginpayment.PirtchLoginPaymentScreenEvents
import org.pirtch.registration.screens.pirtchloginpayment.PirtchLoginPaymentViewModel
import org.pirtch.registration.screens.totpentry.TotpEntryScreen
import org.pirtch.registration.screens.totpentry.TotpEntryViewModel
import org.pirtch.registration.screens.twofactorselection.TwoFactorMethod
import org.pirtch.registration.screens.twofactorselection.TwoFactorSelectionAction
import org.pirtch.registration.screens.twofactorselection.TwoFactorSelectionScreen
import org.pirtch.registration.screens.twofactorselection.TwoFactorSelectionScreenEvents
import org.pirtch.registration.screens.twofactorselection.TwoFactorSelectionViewModel
import org.pirtch.registration.screens.twofactorselection.WebAuthnParameters
import org.pirtch.registration.screens.util.navigateBack
import org.pirtch.registration.screens.util.navigateTo
import org.pirtch.registration.screens.verificationcode.VerificationCodeScreen
import org.pirtch.registration.screens.verificationcode.VerificationCodeViewModel
import org.pirtch.registration.screens.welcome.WelcomeScreen
import org.pirtch.registration.screens.welcome.WelcomeScreenActions
import org.pirtch.registration.screens.welcome.WelcomeScreenViewModel
import org.pirtch.registration.util.AccountEntropyPoolParceler
import org.pirtch.registration.util.SessionMetadataParceler
import org.pirtch.registration.util.SvrCredentialsParceler
import org.pirtch.pirtchlogin.pdf.PirtchLoginPdfRenderer
import org.pirtch.pirtchlogin.viewdetails.PirtchLoginViewDetailsScreen

/**
 * Navigation routes for the registration flow.
 * Using @Serializable and NavKey for type-safe navigation with Navigation 3.
 */
@Serializable
@Parcelize
sealed interface RegistrationRoute : NavKey, Parcelable {
  @Serializable
  data object Welcome : RegistrationRoute

  @Serializable
  data class Permissions(val nextRoute: RegistrationRoute) : RegistrationRoute

  @Serializable
  data class AllowNotifications(val nextRoute: RegistrationRoute) : RegistrationRoute

  @Serializable
  data class LinkAccount(val showCreateAccount: Boolean = true) : RegistrationRoute

  @Serializable
  data object MessageSync : RegistrationRoute

  @Serializable
  data object PhoneNumberEntry : RegistrationRoute

  @Serializable
  data class CountryCodePicker(val country: Country? = null) : RegistrationRoute

  @Serializable
  data object VerificationCodeEntry : RegistrationRoute

  /** Buy a Pirtch Login (or declare an existing one) in order to register without a phone number. */
  @Serializable
  data object PirtchLoginPayment : RegistrationRoute

  /** Presents a freshly-purchased Pirtch Login and asks the user to save it. */
  @Serializable
  data object PirtchLoginInfo : RegistrationRoute

  /** Shows the full keys that make up the user's Pirtch Login and offers ways to save them. */
  @Serializable
  data object PirtchLoginViewDetails : RegistrationRoute

  /** Spells out a freshly-purchased Pirtch Login so the user can record it themselves. */
  @Serializable
  data object PirtchLoginViewDetailsForManualSave : RegistrationRoute

  /** Typing back a freshly-purchased Pirtch Login to prove it was recorded correctly. */
  @Serializable
  data object PirtchLoginManualSaveConfirmation : RegistrationRoute

  /**
   * Logging in with a Pirtch Login the user already owns: the account ID and the recovery key that pairs with it.
   *
   * [prefilledAccountId] is the raw account ID the user already typed on an earlier screen, if any.
   */
  @Serializable
  data class PirtchLoginCredentialEntry(val prefilledAccountId: String? = null) : RegistrationRoute {
    override fun toString(): String = "PirtchLoginCredentialEntry(prefilledAccountId=${prefilledAccountId?.censor()})"
  }

  /** Choosing which second factor to authenticate with when logging in requires two-factor authentication. */
  @Serializable
  data class TwoFactorSelection(val methods: List<TwoFactorMethod>) : RegistrationRoute

  /** Authenticating with a passkey when that's the only second factor the account has. */
  @Serializable
  data class PasskeyVerification(val parameters: WebAuthnParameters) : RegistrationRoute

  /** Entering the six-digit code from the user's authenticator app. */
  @Serializable
  data object TotpEntry : RegistrationRoute

  /** Optional username selection for a phone-numberless account. */
  @Serializable
  data object AddUsername : RegistrationRoute

  @Serializable
  @TypeParceler<SessionMetadata, SessionMetadataParceler>
  data class Captcha(val session: SessionMetadata) : RegistrationRoute

  @Serializable
  data object PinEntryForSvrRestore : RegistrationRoute

  @Serializable
  @TypeParceler<SvrCredentials, SvrCredentialsParceler>
  data class PinEntryForRegistrationLock(
    val timeRemaining: Long,
    val svrCredentials: SvrCredentials
  ) : RegistrationRoute

  @Serializable
  @TypeParceler<SvrCredentials, SvrCredentialsParceler>
  data class PinEntryForSmsBypass(val svrCredentials: SvrCredentials) : RegistrationRoute

  @Serializable
  data class AccountLocked(val timeRemainingMs: Long) : RegistrationRoute

  @Serializable
  data object PinCreate : RegistrationRoute

  @Serializable
  @TypeParceler<AccountEntropyPool?, AccountEntropyPoolParceler>
  data class ArchiveRestoreSelection(
    val restoreOptions: List<ArchiveRestoreOption>,
    val registeredState: RegisteredState,
    @Serializable(with = AccountEntropyPoolSerializer::class) val aep: AccountEntropyPool? = null
  ) : RegistrationRoute {
    companion object {

      fun forQuickRestore(aep: AccountEntropyPool, hasRemoteBackup: Boolean, hasPin: Boolean): ArchiveRestoreSelection {
        return ArchiveRestoreSelection(
          restoreOptions = buildList {
            if (hasRemoteBackup) {
              add(ArchiveRestoreOption.PirtchSecureBackup)
            }
            add(ArchiveRestoreOption.LocalBackup)
            add(ArchiveRestoreOption.DeviceTransfer)
            add(ArchiveRestoreOption.None)
          },
          registeredState = if (hasPin) RegisteredState.RegisteredAndPinKnown else RegisteredState.RegisteredAndPinUnknown,
          aep = aep
        )
      }

      fun forManualRestore(): ArchiveRestoreSelection {
        return ArchiveRestoreSelection(
          restoreOptions = buildList {
            add(ArchiveRestoreOption.PirtchSecureBackup)
            add(ArchiveRestoreOption.LocalBackup)
            add(ArchiveRestoreOption.None)
          },
          registeredState = RegisteredState.NotRegistered
        )
      }

      fun forPostRegisterWithPinUnknown(): ArchiveRestoreSelection {
        return ArchiveRestoreSelection(
          restoreOptions = buildList {
            add(ArchiveRestoreOption.PirtchSecureBackup)
            add(ArchiveRestoreOption.LocalBackup)
            add(ArchiveRestoreOption.None)
          },
          registeredState = RegisteredState.RegisteredAndPinUnknown
        )
      }

      fun forPostRegisterWithPinKnown(): ArchiveRestoreSelection {
        return ArchiveRestoreSelection(
          restoreOptions = buildList {
            add(ArchiveRestoreOption.PirtchSecureBackup)
            add(ArchiveRestoreOption.LocalBackup)
            add(ArchiveRestoreOption.None)
          },
          registeredState = RegisteredState.RegisteredAndPinKnown
        )
      }

      /**
       * For an account reclaimed with an [aep] the user typed in, so either restore source can be read straight away
       * without asking for a PIN.
       */
      fun forPostRegisterWithKnownAep(aep: AccountEntropyPool, hasRemoteBackup: Boolean): ArchiveRestoreSelection {
        return ArchiveRestoreSelection(
          restoreOptions = buildList {
            if (hasRemoteBackup) {
              add(ArchiveRestoreOption.PirtchSecureBackup)
            }
            add(ArchiveRestoreOption.LocalBackup)
            add(ArchiveRestoreOption.None)
          },
          registeredState = RegisteredState.RegisteredAndPinKnown,
          aep = aep
        )
      }
    }
  }

  @Serializable
  @TypeParceler<AccountEntropyPool?, AccountEntropyPoolParceler>
  data class LocalBackupRestore(
    val isPreRegistration: Boolean,
    @Serializable(with = AccountEntropyPoolSerializer::class) val aep: AccountEntropyPool? = null
  ) : RegistrationRoute

  @Serializable
  data object EnterLocalBackupV1Passphrase : RegistrationRoute

  /**
   * Recovery key entry for a local V2 backup.
   *
   * When [isPreRegistration] is true (pre-registration manual restore), submitting the key first verifies it can
   * decrypt the backup at [backupUri], then registers the account via the recovery password derived from it. A backup
   * belonging to a different account is surfaced to the user, who can choose to restore it after verifying over SMS.
   * When false (already registered), the key is simply handed back to the restore screen to decrypt the backup.
   */
  @Serializable
  data class EnterAepForLocalBackup(
    val isPreRegistration: Boolean = false,
    val backupUri: String? = null
  ) : RegistrationRoute

  @Serializable
  data class EnterAepForRemoteBackupPreRegistration(val e164: String) : RegistrationRoute

  @Serializable
  data object EnterAepForRemoteBackupPostRegistration : RegistrationRoute

  /**
   * @param backwardNavigationAllowed Whether the user can reasonably go backwards in the nav graph.
   */
  @Serializable
  @TypeParceler<AccountEntropyPool, AccountEntropyPoolParceler>
  data class RemoteRestore(
    @Serializable(with = AccountEntropyPoolSerializer::class) val aep: AccountEntropyPool,
    val backwardNavigationAllowed: Boolean = false
  ) : RegistrationRoute

  @Serializable
  data object QuickRestoreQrScan : RegistrationRoute

  @Serializable
  data object Transfer : RegistrationRoute

  @Serializable
  data object DeviceTransferInstructions : RegistrationRoute

  @Serializable
  data object DeviceTransferSetup : RegistrationRoute

  @Serializable
  data object DeviceTransferProgress : RegistrationRoute

  @Serializable
  data object DeviceTransferComplete : RegistrationRoute

  @Serializable
  data object FullyComplete : RegistrationRoute
}

private const val CAPTCHA_RESULT = "captcha_token"
private const val COUNTRY_CODE_RESULT = "country_code_result"
private const val BACKUP_CREDENTIAL_RESULT = "backup_credential_result"
private const val AEP_FOR_LOCAL_BACKUP_RESULT = "aep_for_local_backup_result"
private const val LOCAL_BACKUP_RESTORE_RESULT = "local_backup_restore_result"
private const val AEP_FOR_REMOTE_BACKUP_RESULT = "aep_for_remote_backup_result"
private const val TWO_FACTOR_CODE_RESULT = "two_factor_code_result"
private const val PASSKEY_ASSERTION_RESULT = "passkey_assertion_result"

private const val DO_NOT_SHARE_LOGIN_LEARN_MORE_URL = "https://support.signal.org/hc/articles/9932566320410"

private const val TAG = "RegistrationNavigation"

/**
 * Sets up the navigation graph for the registration flow using Navigation 3.
 *
 * @param registrationViewModel Optional ViewModel for testing. If null, creates one internally, along with the
 *   [RegistrationRepository] it owns.
 * @param startFresh When true, any persisted registration data is not restored and the user starts the flow fresh from
 *   the beginning.
 * @param permissionsState Optional permissions state for testing. If null, creates one internally.
 * @param startDestination Optional route to open directly as the sole start destination, instead of showing [RegistrationRoute.Welcome] or restoring a previous flow.
 * @param modifier Modifier to be applied to the NavDisplay.
 * @param onRegistrationComplete Callback invoked when registration is successfully completed.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun RegistrationNavHost(
  registrationViewModel: RegistrationViewModel? = null,
  startFresh: Boolean = false,
  permissionsState: MultiplePermissionsState? = null,
  startDestination: RegistrationRoute? = null,
  modifier: Modifier = Modifier,
  onRegistrationComplete: () -> Unit = {}
) {
  val context = LocalContext.current
  val viewModel: RegistrationViewModel = registrationViewModel ?: viewModel {
    RegistrationViewModel(RegistrationRepository.create(context), createSavedStateHandle(), startDestination, startFresh)
  }

  val registrationState by viewModel.state.collectAsStateWithLifecycle()

  if (registrationState.isRestoringNavigationState) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      CircularProgressIndicator()
    }
    return
  }

  val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
  LaunchedEffect(viewModel, backDispatcher) {
    viewModel.finishRequests.collect {
      backDispatcher?.onBackPressed()
    }
  }

  val entryProvider = entryProvider {
    navigationEntries(
      registrationRepository = viewModel.repository,
      registrationViewModel = viewModel,
      permissionsState = permissionsState,
      onRegistrationComplete = onRegistrationComplete
    )
  }

  val decorators = listOf(
    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
    rememberViewModelStoreNavEntryDecorator()
  )

  val entries = rememberDecoratedNavEntries(
    backStack = registrationState.backStack,
    entryDecorators = decorators,
    entryProvider = entryProvider
  )

  NavDisplay(
    entries = entries,
    onBack = { viewModel.onEvent(RegistrationFlowEvent.NavigateBack) },
    modifier = modifier,
    transitionSpec = { TransitionSpecs.HorizontalSlide.transitionSpec },
    popTransitionSpec = {
      when {
        initialState.key.toString().startsWith("EnterAepForLocalBackup") || initialState.key == RegistrationRoute.EnterAepForRemoteBackupPreRegistration.toString() -> {
          TransitionSpecs.HorizontalSlide.transitionSpec
        }

        initialState.key == RegistrationRoute.LocalBackupRestore.toString() && targetState.key == RegistrationRoute.PhoneNumberEntry.toString() -> {
          TransitionSpecs.HorizontalSlide.transitionSpec
        }

        else -> {
          TransitionSpecs.HorizontalSlide.popTransitionSpec
        }
      }
    },
    predictivePopTransitionSpec = { TransitionSpecs.HorizontalSlide.predictivePopTransitionSpec }
  )
}

private fun EntryProviderScope<NavKey>.navigationEntries(
  registrationRepository: RegistrationRepository,
  registrationViewModel: RegistrationViewModel,
  permissionsState: MultiplePermissionsState?,
  onRegistrationComplete: () -> Unit
) {
  val parentEventEmitter: (RegistrationFlowEvent) -> Unit = registrationViewModel::onEvent

  // --- Welcome Screen
  entry<RegistrationRoute.Welcome> {
    val context = LocalContext.current
    val termsAndPrivacyUrl = stringResource(R.string.terms_and_privacy_policy_url)
    val viewModel: WelcomeScreenViewModel = viewModel {
      WelcomeScreenViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        hasPermissions = { RegistrationPermissions.hasAllRequiredPermissions(context) },
        getRequiredLinkedDevicePermission = { registrationViewModel.getRequiredLinkedDevicePermission() }
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectActions(viewModel.actions) { action ->
      when (action) {
        WelcomeScreenActions.ViewTermsAndPrivacy -> openUrl(context, termsAndPrivacyUrl)
      }
    }

    WelcomeScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // --- Permissions Screen
  entry<RegistrationRoute.Permissions> { key ->
    val context = LocalContext.current
    val onProceed = { parentEventEmitter.navigateTo(key.nextRoute) }
    val localPermissionsState = permissionsState ?: rememberMultiplePermissionsState(
      permissions = RegistrationPermissions.getRequiredPermissions(context),
      onPermissionsResult = { onProceed() }
    )
    PermissionsScreen(
      permissionsState = localPermissionsState,
      onProceed = onProceed
    )
  }

  // --- Allow Notifications Screen
  entry<RegistrationRoute.AllowNotifications> { key ->
    val onProceed = { parentEventEmitter.navigateTo(key.nextRoute) }
    val localPermissionState = rememberPermissionState(
      permission = registrationViewModel.getRequiredLinkedDevicePermission()!!,
      onPermissionResult = { onProceed() }
    )

    AllowNotificationsScreen(
      permissionState = localPermissionState,
      onProceed = onProceed
    )
  }

  // --- Link account Screen
  entry<RegistrationRoute.LinkAccount> { key ->
    val viewModel: LinkAccountViewModel = viewModel {
      LinkAccountViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        showCreateAccount = key.showCreateAccount
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val url = "https://support.signal.org/hc/en-us/articles/360007320551"
    CollectActions(viewModel.actions) { action ->
      when (action) {
        LinkAccountScreenAction.OpenGetHelpArticle -> openUrl(context, url)
      }
    }

    LinkAccountScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // --- Message Sync Screen
  entry<RegistrationRoute.MessageSync> {
    val viewModel: MessageSyncViewModel = viewModel {
      MessageSyncViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val url = "https://support.signal.org/hc/articles/360007320391"
    CollectActions(viewModel.actions) { action ->
      when (action) {
        MessageSyncScreenAction.OpenLearnMoreArticle -> openUrl(context, url)
      }
    }

    MessageSyncScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Phone Number Entry Screen
  entry<RegistrationRoute.PhoneNumberEntry> {
    val viewModel: PhoneNumberEntryViewModel = viewModel {
      PhoneNumberEntryViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    ResultEffect<String?>(registrationViewModel.resultBus, CAPTCHA_RESULT) { captchaToken ->
      if (captchaToken != null) {
        viewModel.onEvent(PhoneNumberEntryScreenEvents.CaptchaCompleted(captchaToken))
      }
    }

    ResultEffect<Country?>(registrationViewModel.resultBus, COUNTRY_CODE_RESULT) { country ->
      if (country != null) {
        viewModel.onEvent(PhoneNumberEntryScreenEvents.CountrySelected(country.countryCode, country.regionCode, country.name, country.emoji))
      }
    }

    ResultEffect<LocalBackupRestoreResult>(registrationViewModel.resultBus, LOCAL_BACKUP_RESTORE_RESULT) { result ->
      viewModel.onEvent(PhoneNumberEntryScreenEvents.LocalBackupRestoreCompleted(result))
    }

    ResultEffect<EnterAepForRemoteBackupResult>(registrationViewModel.resultBus, AEP_FOR_REMOTE_BACKUP_RESULT) { result ->
      when (result) {
        EnterAepForRemoteBackupResult.VerifyWithSms -> viewModel.onEvent(PhoneNumberEntryScreenEvents.RemoteBackupRestoreDeferredToSms)
      }
    }

    PhoneNumberScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Country Code Picker
  entry<RegistrationRoute.CountryCodePicker>(metadata = TransitionSpecs.VerticalSlide.metadata) { key ->
    val viewModel: CountryCodePickerViewModel = viewModel {
      CountryCodePickerViewModel(
        repository = CountryCodePickerRepository(),
        parentEventEmitter = parentEventEmitter,
        resultBus = registrationViewModel.resultBus,
        resultKey = COUNTRY_CODE_RESULT,
        initialCountry = key.country
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    CountryCodePickerScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Captcha Screen
  entry<RegistrationRoute.Captcha> {
    CaptchaScreen(
      state = CaptchaState(
        captchaUrl = registrationRepository.getCaptchaUrl()
      ),
      onEvent = { event ->
        when (event) {
          is CaptchaScreenEvents.CaptchaCompleted -> {
            registrationViewModel.resultBus.sendResult(CAPTCHA_RESULT, event.token)
            parentEventEmitter.navigateBack()
          }

          CaptchaScreenEvents.Cancel -> {
            parentEventEmitter.navigateBack()
          }
        }
      }
    )
  }

  // -- Verification Code Entry Screen
  entry<RegistrationRoute.VerificationCodeEntry> {
    val context = LocalContext.current.applicationContext
    val viewModel: VerificationCodeViewModel = viewModel {
      VerificationCodeViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        smsCodeEvents = VerificationCodeViewModel.smsCodeFlow(context)
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    VerificationCodeScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login Payment Screen
  entry<RegistrationRoute.PirtchLoginPayment> {
    val viewModel: PirtchLoginPaymentViewModel = viewModel {
      PirtchLoginPaymentViewModel(
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = LocalActivity.current
    val purchaseScope = rememberCoroutineScope()
    CollectActions(viewModel.actions) { action ->
      when (action) {
        PirtchLoginPaymentScreenActions.OpenLearnMoreArticle -> openUrl(context, PirtchLoginCredentialEntryScreenActions.NEED_HELP_ARTICLE_URL)

        PirtchLoginPaymentScreenActions.OpenPaymentUnavailableArticle -> openUrl(context, "https://support.signal.org/hc/articles/11228705649690")

        is PirtchLoginPaymentScreenActions.LaunchPurchaseFlow -> {
          purchaseScope.launch {
            val result = if (activity != null) {
              action.launcher.launch(activity)
            } else {
              OneTimePurchaseResult.Unavailable
            }
            viewModel.onEvent(PirtchLoginPaymentScreenEvents.PurchaseFlowCompleted(result))
          }
        }

        PirtchLoginPaymentScreenActions.MakeGooglePlayServicesAvailable -> {
          if (activity != null) {
            GoogleApiAvailability.getInstance()
              .makeGooglePlayServicesAvailable(activity)
              .addOnCompleteListener { viewModel.onEvent(PirtchLoginPaymentScreenEvents.Foregrounded) }
          }
        }

        PirtchLoginPaymentScreenActions.OpenPlayStore -> PlayStoreUtil.openPlayStoreHome(context)
      }
    }

    PirtchLoginPaymentScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login Info Screen
  entry<RegistrationRoute.PirtchLoginInfo> {
    val context = LocalContext.current
    val credentialManagerScope = rememberCoroutineScope()
    val viewModel: PirtchLoginInfoViewModel = viewModel {
      PirtchLoginInfoViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        isPasswordManagerAvailable = PirtchCredentialManager.isSupported(context),
        isGooglePasswordManagerDefault = PirtchCredentialManager.isGooglePasswordManagerDefault(context)
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    CollectActions(viewModel.actions) { action ->
      when (action) {
        is PirtchLoginInfoScreenActions.SaveToPasswordManager -> {
          credentialManagerScope.launch {
            val result = PirtchCredentialManager.saveCredential(
              activityContext = context,
              username = action.accountId,
              password = action.recoveryKey
            )
            viewModel.onEvent(PirtchLoginInfoScreenEvents.SaveToPasswordManagerCompleted(result))
          }
        }

        is PirtchLoginInfoScreenActions.ReadBackFromPasswordManager -> {
          credentialManagerScope.launch {
            val credential = PirtchCredentialManager.getCredential(activityContext = context, id = action.accountId)
            viewModel.onEvent(PirtchLoginInfoScreenEvents.SavedCredentialRetrieved(credential))
          }
        }

        PirtchLoginInfoScreenActions.ShowNoPasswordManagerAvailable -> {
          Toast.makeText(context, R.string.PirtchLoginInfoScreen__no_password_manager_available, Toast.LENGTH_LONG).show()
        }
      }
    }

    PirtchLoginInfoScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login View Details Screen
  entry<RegistrationRoute.PirtchLoginViewDetails> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel: RegistrationPirtchLoginDetailsViewModel = viewModel {
      RegistrationPirtchLoginDetailsViewModel(
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      if (uri != null) {
        scope.launch {
          val result = PirtchLoginPdfRenderer.renderTo(context, uri, viewModel.state.value.accountKey, viewModel.state.value.recoveryKeyGroups)
          if (result is Result.Failure) {
            Toast.makeText(context, result.failure.userMessageRes, Toast.LENGTH_LONG).show()
          }
        }
      }
    }

    CollectActions(viewModel.actions) { action ->
      when (action) {
        RegistrationPirtchLoginDetailsAction.LaunchSaveAsPdf -> savePdfLauncher.launch(PirtchLoginPdfRenderer.suggestedFileName(context))

        RegistrationPirtchLoginDetailsAction.OpenDoNotShareLearnMoreArticle -> openUrl(context, DO_NOT_SHARE_LOGIN_LEARN_MORE_URL)

        is RegistrationPirtchLoginDetailsAction.CopyTextToClipboard -> Util.copyToClipboardSensitive(context, action.text)
      }
    }

    PirtchLoginViewDetailsScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login View Details For Manual Save Screen
  entry<RegistrationRoute.PirtchLoginViewDetailsForManualSave> {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val viewModel: PirtchLoginViewDetailsForManualSaveViewModel = viewModel {
      PirtchLoginViewDetailsForManualSaveViewModel(
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    val savePdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
      if (uri != null) {
        scope.launch {
          val result = PirtchLoginPdfRenderer.renderTo(context, uri, viewModel.state.value.accountId, viewModel.state.value.recoveryKeyGroups)
          if (result is Result.Failure) {
            Toast.makeText(context, result.failure.userMessageRes, Toast.LENGTH_LONG).show()
          }
        }
      }
    }

    CollectActions(viewModel.actions) { action ->
      when (action) {
        PirtchLoginViewDetailsForManualSaveScreenActions.LaunchSaveAsPdf -> savePdfLauncher.launch(PirtchLoginPdfRenderer.suggestedFileName(context))

        PirtchLoginViewDetailsForManualSaveScreenActions.OpenDoNotShareLearnMoreArticle -> openUrl(context, DO_NOT_SHARE_LOGIN_LEARN_MORE_URL)

        is PirtchLoginViewDetailsForManualSaveScreenActions.CopyTextToClipboard -> Util.copyToClipboardSensitive(context, action.text)
      }
    }

    PirtchLoginViewDetailsForManualSaveScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login Manual Save Confirmation Screen
  entry<RegistrationRoute.PirtchLoginManualSaveConfirmation> {
    val viewModel: PirtchLoginManualSaveConfirmationViewModel = viewModel {
      PirtchLoginManualSaveConfirmationViewModel(
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    PirtchLoginCredentialEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Pirtch Login Credential Entry Screen
  entry<RegistrationRoute.PirtchLoginCredentialEntry> { key ->
    val context = LocalContext.current
    val viewModel: PirtchLoginCredentialEntryViewModel = viewModel {
      PirtchLoginCredentialEntryViewModel(
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent,
        arePasskeysSupported = PirtchPasskeyManager.isSupported(context),
        prefilledAccountId = key.prefilledAccountId
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectActions(viewModel.actions) { action ->
      when (action) {
        PirtchLoginCredentialEntryScreenActions.OpenNeedHelpArticle -> openUrl(context, PirtchLoginCredentialEntryScreenActions.NEED_HELP_ARTICLE_URL)
      }
    }

    ResultEffect<String>(registrationViewModel.resultBus, TWO_FACTOR_CODE_RESULT) { code ->
      viewModel.onEvent(PirtchLoginCredentialEntryScreenEvents.TwoFactorCodeEntered(code))
    }

    ResultEffect<String>(registrationViewModel.resultBus, PASSKEY_ASSERTION_RESULT) { responseJson ->
      viewModel.onEvent(PirtchLoginCredentialEntryScreenEvents.PasskeyAssertionReceived(responseJson))
    }

    PirtchLoginCredentialEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Two-Factor Method Selection Screen
  entry<RegistrationRoute.TwoFactorSelection> { key ->
    val viewModel: TwoFactorSelectionViewModel = viewModel {
      TwoFactorSelectionViewModel(
        methods = key.methods,
        parentEventEmitter = parentEventEmitter
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    CollectActions(viewModel.actions) { action ->
      when (action) {
        is TwoFactorSelectionAction.AuthenticateWithPasskey -> {
          if (activity == null) {
            Log.w(TAG, "[TwoFactorSelection] No activity to show the passkey provider's sheet on. Leaving the user on the selection screen.")
            viewModel.onEvent(TwoFactorSelectionScreenEvents.PasskeyCeremonyFailed)
          } else {
            scope.launch {
              runPasskeyAssertion(
                activityContext = activity,
                relyingPartyId = RegistrationDependencies.get().webAuthnRelyingPartyId,
                parameters = action.parameters,
                resultBus = registrationViewModel.resultBus,
                parentEventEmitter = parentEventEmitter,
                onCeremonyFailed = { viewModel.onEvent(TwoFactorSelectionScreenEvents.PasskeyCeremonyFailed) }
              )
            }
          }
        }
      }
    }

    TwoFactorSelectionScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Passkey Verification Screen
  entry<RegistrationRoute.PasskeyVerification> { key ->
    val viewModel: PasskeyVerificationViewModel = viewModel {
      PasskeyVerificationViewModel(
        parameters = key.parameters,
        parentEventEmitter = parentEventEmitter
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    CollectActions(viewModel.actions) { action ->
      when (action) {
        is PasskeyVerificationAction.AuthenticateWithPasskey -> {
          if (activity == null) {
            Log.w(TAG, "[PasskeyVerification] No activity to show the passkey provider's sheet on. Leaving the user on the verification screen.")
            viewModel.onEvent(PasskeyVerificationScreenEvents.PasskeyCeremonyFailed)
          } else {
            scope.launch {
              runPasskeyAssertion(
                activityContext = activity,
                relyingPartyId = RegistrationDependencies.get().webAuthnRelyingPartyId,
                parameters = action.parameters,
                resultBus = registrationViewModel.resultBus,
                parentEventEmitter = parentEventEmitter,
                onCeremonyFailed = { viewModel.onEvent(PasskeyVerificationScreenEvents.PasskeyCeremonyFailed) }
              )
            }
          }
        }
      }
    }

    PasskeyVerificationScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- TOTP Code Entry Screen
  entry<RegistrationRoute.TotpEntry> {
    val viewModel: TotpEntryViewModel = viewModel {
      TotpEntryViewModel(
        parentEventEmitter = parentEventEmitter,
        resultBus = registrationViewModel.resultBus,
        resultKey = TWO_FACTOR_CODE_RESULT
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    TotpEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Add Username Screen
  entry<RegistrationRoute.AddUsername> {
    val viewModel: AddUsernameViewModel = viewModel {
      AddUsernameViewModel(
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    CollectActions(viewModel.actions) { action ->
      when (action) {
        AddUsernameScreenActions.OpenLearnMoreArticle -> openUrl(context, "https://support.signal.org/hc/articles/6712070553754")
      }
    }

    AddUsernameScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- SVR Restore PIN Entry Screen (for users with existing backup data)
  entry<RegistrationRoute.PinEntryForSvrRestore> {
    val viewModel: PinEntryForSvrRestoreViewModel = viewModel {
      PinEntryForSvrRestoreViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    PinEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- PIN Creation Screen (for new users creating their first PIN)
  entry<RegistrationRoute.PinCreate> {
    val viewModel: PinCreationViewModel = viewModel {
      PinCreationViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    CollectActions(viewModel.actions) { action ->
      when (action) {
        PinCreationScreenActions.OpenLearnMoreArticle -> openUrl(context, "https://support.signal.org/hc/articles/360007059792")
      }
    }

    PinCreationScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Registration Lock PIN Entry Screen
  entry<RegistrationRoute.PinEntryForRegistrationLock> { key ->
    val viewModel: PinEntryForRegistrationLockViewModel = viewModel {
      PinEntryForRegistrationLockViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        timeRemaining = key.timeRemaining,
        svrCredentials = key.svrCredentials
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    PinEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- SMS Bypass PIN Entry Screen
  entry<RegistrationRoute.PinEntryForSmsBypass> { key ->
    val viewModel: PinEntryForSmsBypassViewModel = viewModel {
      PinEntryForSmsBypassViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        svrCredentials = key.svrCredentials
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    PinEntryScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Account Locked Screen
  entry<RegistrationRoute.AccountLocked> { key ->
    val daysRemaining = (key.timeRemainingMs / (1000 * 60 * 60 * 24)).toInt()
    val context = LocalContext.current
    val learnMoreUrl = stringResource(R.string.AccountLockedScreen__learn_more_url)
    AccountLockedScreen(
      state = AccountLockedState(daysRemaining = daysRemaining),
      onEvent = { event ->
        when (event) {
          AccountLockedScreenEvents.Next -> {
            // TODO: Navigate to appropriate next screen (likely back to welcome or phone entry)
            parentEventEmitter.navigateTo(RegistrationRoute.Welcome)
          }

          AccountLockedScreenEvents.LearnMore -> openUrl(context, learnMoreUrl)
        }
      }
    )
  }

  // -- Archive Restore Selection for Quick Restore Screen
  entry<RegistrationRoute.ArchiveRestoreSelection> { key ->
    val viewModel: ArchiveRestoreSelectionViewModel = viewModel {
      ArchiveRestoreSelectionViewModel(
        restoreOptions = key.restoreOptions,
        registeredState = key.registeredState,
        knownAep = key.aep,
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    ArchiveRestoreSelectionScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Remote Restore Screen
  entry<RegistrationRoute.RemoteRestore> { key ->
    val viewModel: RemoteBackupRestoreViewModel = viewModel {
      RemoteBackupRestoreViewModel(
        aep = key.aep,
        canNavigateBackwards = key.backwardNavigationAllowed,
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    RemoteRestoreScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Local Backup Restore Screen
  entry<RegistrationRoute.LocalBackupRestore> { key ->
    val viewModel: LocalBackupRestoreViewModel = viewModel {
      LocalBackupRestoreViewModel(
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        isPreRegistration = key.isPreRegistration,
        knownAep = key.aep,
        resultBus = registrationViewModel.resultBus,
        resultKey = LOCAL_BACKUP_RESTORE_RESULT
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    ResultEffect<String?>(registrationViewModel.resultBus, BACKUP_CREDENTIAL_RESULT) { passphrase ->
      if (passphrase != null) {
        viewModel.onEvent(LocalBackupRestoreEvents.PassphraseSubmitted(passphrase))
      }
    }

    ResultEffect<EnterAepForLocalBackupResult>(registrationViewModel.resultBus, AEP_FOR_LOCAL_BACKUP_RESULT) { result ->
      when (result) {
        is EnterAepForLocalBackupResult.RestoreReady -> viewModel.onEvent(LocalBackupRestoreEvents.PassphraseSubmitted(result.key))
        is EnterAepForLocalBackupResult.RegistrationDeferredToSms -> viewModel.onEvent(LocalBackupRestoreEvents.RegistrationDeferredToSms)
      }
    }

    LocalBackupRestoreScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  // -- Enter Backup Passphrase (V1)
  entry<RegistrationRoute.EnterLocalBackupV1Passphrase> {
    EnterLocalBackupV1PassphaseScreen(
      onSubmit = { passphrase ->
        registrationViewModel.resultBus.sendResult(BACKUP_CREDENTIAL_RESULT, passphrase)
        parentEventEmitter.navigateBack()
      },
      onCancel = {
        parentEventEmitter.navigateBack()
      }
    )
  }

  // TODO I think we can re-use the screen but attach different viewmodels to progress forward rather than do for-result flows?

  // -- Enter AEP
  entry<RegistrationRoute.EnterAepForLocalBackup> { key ->
    val context = LocalContext.current
    val viewModel: EnterAepForLocalBackupViewModel = viewModel {
      EnterAepForLocalBackupViewModel(
        isPreRegistration = key.isPreRegistration,
        backupUri = key.backupUri,
        repository = registrationRepository,
        parentState = registrationViewModel.state,
        parentEventEmitter = registrationViewModel::onEvent,
        resultBus = registrationViewModel.resultBus,
        resultKey = AEP_FOR_LOCAL_BACKUP_RESULT,
        isPasswordManagerAvailable = PirtchCredentialManager.isSupported(context)
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    EnterAepScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  entry<RegistrationRoute.EnterAepForRemoteBackupPreRegistration> { key ->
    val context = LocalContext.current
    val viewModel: EnterAepForRemoteBackupPreRegistrationViewModel = viewModel {
      EnterAepForRemoteBackupPreRegistrationViewModel(
        e164 = key.e164,
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent,
        resultBus = registrationViewModel.resultBus,
        resultKey = AEP_FOR_REMOTE_BACKUP_RESULT,
        isPasswordManagerAvailable = PirtchCredentialManager.isSupported(context)
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    CollectActions(viewModel.actions) { action ->
      when (action) {
        EnterAepScreenActions.OpenRecoveryKeyHelpArticle -> openUrl(context, "https://support.signal.org/hc/articles/9708267671322")
      }
    }

    EnterAepScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  entry<RegistrationRoute.EnterAepForRemoteBackupPostRegistration> {
    val context = LocalContext.current
    val viewModel: EnterAepForRemoteBackupPostRegistrationViewModel = viewModel {
      EnterAepForRemoteBackupPostRegistrationViewModel(
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent,
        isPasswordManagerAvailable = PirtchCredentialManager.isSupported(context)
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    EnterAepScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  entry<RegistrationRoute.QuickRestoreQrScan> {
    val viewModel: QuickRestoreQrViewModel = viewModel {
      QuickRestoreQrViewModel(
        repository = registrationRepository,
        parentEventEmitter = registrationViewModel::onEvent
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    QuickRestoreQrScreen(
      state = state,
      onEvent = { viewModel.onEvent(it) }
    )
  }

  entry<RegistrationRoute.Transfer> {
    // TODO: Implement TransferScreen
  }

  // -- Device Transfer: Instructions
  entry<RegistrationRoute.DeviceTransferInstructions> {
    val viewModel: DeviceTransferInstructionsViewModel = viewModel {
      DeviceTransferInstructionsViewModel(parentEventEmitter)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    DeviceTransferInstructionsScreen(
      state = state,
      onEvent = viewModel::onEvent
    )
  }

  // -- Device Transfer: Setup (permissions, wifi, verify SAS)
  entry<RegistrationRoute.DeviceTransferSetup> {
    val context = LocalContext.current.applicationContext
    val viewModel: DeviceTransferSetupViewModel = viewModel {
      DeviceTransferSetupViewModel(
        context = context,
        networkController = RegistrationDependencies.get().networkController,
        setupEvents = DeviceTransferSetupViewModel.transferStatusFlow(),
        parentState = registrationViewModel.state,
        parentEventEmitter = parentEventEmitter
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    DeviceTransferSetupScreen(
      state = state,
      onEvent = viewModel::onEvent
    )
  }

  // -- Device Transfer: Progress (receiving + importing)
  entry<RegistrationRoute.DeviceTransferProgress> {
    val context = LocalContext.current.applicationContext
    val viewModel: DeviceTransferProgressViewModel = viewModel {
      DeviceTransferProgressViewModel(
        context = context,
        progressEvents = DeviceTransferProgressViewModel.restoreStatusFlow(),
        parentEventEmitter = parentEventEmitter
      )
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val showCancelDialog by viewModel.showCancelDialog.collectAsState()
    DeviceTransferProgressScreen(
      state = state,
      showCancelDialog = showCancelDialog,
      onEvent = viewModel::onEvent
    )
  }

  // -- Device Transfer: Complete
  entry<RegistrationRoute.DeviceTransferComplete> {
    val viewModel: DeviceTransferCompleteViewModel = viewModel {
      DeviceTransferCompleteViewModel(registrationRepository, parentEventEmitter)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    DeviceTransferCompleteScreen(
      state = state,
      onEvent = viewModel::onEvent
    )
  }

  entry<RegistrationRoute.FullyComplete> {
    LaunchedEffect(Unit) {
      onRegistrationComplete()
    }
  }
}

/**
 * Runs a WebAuthn assertion and, if the user sees it through, hands the result to the login screen that bounced them
 * here. A ceremony that produces nothing leaves them on the selection screen to pick again, and [onCeremonyFailed] is
 * called for the outcomes they didn't choose so the screen can say something went wrong.
 */
private suspend fun runPasskeyAssertion(
  activityContext: Context,
  relyingPartyId: String,
  parameters: WebAuthnParameters,
  resultBus: ResultEventBus,
  parentEventEmitter: (RegistrationFlowEvent) -> Unit,
  onCeremonyFailed: () -> Unit
) {
  val result = PirtchPasskeyManager.getPasskeyAssertion(
    activityContext = activityContext,
    rpId = relyingPartyId,
    challenge = parameters.challenge,
    timeoutSeconds = parameters.timeoutSeconds,
    allowedCredentialIds = parameters.allowedCredentialIds
  )

  when (result) {
    is PasskeyAssertionResult.Success -> {
      resultBus.sendResult(PASSKEY_ASSERTION_RESULT, result.responseJson)
      parentEventEmitter(RegistrationFlowEvent.NavigateBackToScreen(RegistrationRoute.PirtchLoginCredentialEntry()))
    }
    PasskeyAssertionResult.UserCanceled -> {
      Log.i(TAG, "[Passkey] The user backed out of the provider's sheet.")
    }
    PasskeyAssertionResult.NoCredentialAvailable -> {
      Log.w(TAG, "[Passkey] This device holds none of the account's passkeys.")
      onCeremonyFailed()
    }
    PasskeyAssertionResult.CeremonyFailed -> {
      Log.w(TAG, "[Passkey] The assertion ceremony produced nothing usable.")
      onCeremonyFailed()
    }
  }
}

/** Opens [url] in a browser, surfacing a toast if the device has none. */
private fun openUrl(context: Context, url: String) {
  LinkActions.openUrl(context, url) { error ->
    when (error) {
      OpenUrlError.NoBrowserFound -> Toast.makeText(context, R.string.LinkActions_error_no_browser_found, Toast.LENGTH_SHORT).show()
    }
  }
}
