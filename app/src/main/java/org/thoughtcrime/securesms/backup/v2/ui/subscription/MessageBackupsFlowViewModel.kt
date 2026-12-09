/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.ui.subscription

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.timeout
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.reactive.asFlow
import kotlinx.coroutines.withContext
import org.pirtch.core.util.billing.BillingPurchaseResult
import org.pirtch.core.util.concurrent.PirtchDispatchers
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.next
import org.pirtch.donations.InAppPaymentType
import org.thoughtcrime.securesms.backup.DeletionState
import org.thoughtcrime.securesms.backup.v2.BackupRepository
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.components.settings.app.backups.remote.BackupKeyCredentialManagerHandler
import org.thoughtcrime.securesms.components.settings.app.backups.remote.BackupKeySaveState
import org.thoughtcrime.securesms.components.settings.app.subscription.DonationSerializationHelper.toFiatValue
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository
import org.thoughtcrime.securesms.components.settings.app.subscription.RecurringInAppPaymentRepository
import org.thoughtcrime.securesms.components.settings.app.subscription.donate.InAppPaymentError
import org.thoughtcrime.securesms.components.settings.app.subscription.errors.DonationError
import org.thoughtcrime.securesms.components.settings.app.subscription.errors.DonationErrorSource
import org.thoughtcrime.securesms.database.InAppPaymentTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.database.model.databaseprotos.InAppPaymentData
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.InAppPaymentPurchaseTokenJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.net.PirtchNetwork
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.whispersystems.pirtchservice.api.storage.IAPSubscriptionId
import org.whispersystems.pirtchservice.internal.push.SubscriptionsConfiguration
import kotlin.time.Duration.Companion.seconds

class MessageBackupsFlowViewModel(
  private val initialTierSelection: MessageBackupTier?,
  googlePlayApiAvailability: Int,
  private val isCredentialManagerSupported: Boolean,
  private val isPhoneNumberless: Boolean,
  startScreen: MessageBackupsStage = if (PirtchStore.backup.backupTier == null) MessageBackupsStage.EDUCATION else MessageBackupsStage.TYPE_SELECTION
) : ViewModel(), BackupKeyCredentialManagerHandler {

  companion object {
    private val TAG = Log.tag(MessageBackupsFlowViewModel::class)
    private val DEFAULT_BACKUP_TIER: MessageBackupTier = MessageBackupTier.FREE
  }

  private val internalStateFlow = MutableStateFlow(
    MessageBackupsFlowState(
      allBackupTypes = emptyList(),
      googlePlayApiAvailability = GooglePlayServicesAvailability.fromCode(googlePlayApiAvailability),
      currentMessageBackupTier = PirtchStore.backup.backupTier,
      selectedMessageBackupTier = resolveSelectedTier(initialTierSelection, PirtchStore.backup.backupTier),
      startScreen = startScreen,
      isPhoneNumberless = isPhoneNumberless
    )
  )

  val stateFlow: StateFlow<MessageBackupsFlowState> = internalStateFlow
  val deletionState: Flow<DeletionState> = PirtchStore.backup.deletionStateFlow

  init {
    viewModelScope.launch(PirtchDispatchers.IO) {
      internalStateFlow.update {
        it.copy(
          googlePlayBillingAvailability = AppDependencies.billingApi.getApiAvailability()
        )
      }
    }

    viewModelScope.launch {
      PirtchNetwork.archiveService
        .triggerBackupIdReservation()
        .onRight {
          Log.d(TAG, "Successfully triggered backup id reservation.")
          internalStateFlow.update { it.copy(paymentReadyState = MessageBackupsFlowState.PaymentReadyState.READY) }
        }
        .onLeft { error ->
          if (error.isServerRejection) {
            Log.w(TAG, "Failed to trigger backup id reservation. (${error::class.simpleName})")
            internalStateFlow.update { it.copy(paymentReadyState = MessageBackupsFlowState.PaymentReadyState.FAILED) }
          }
        }
    }

    viewModelScope.launch {
      val allBackupTypes: List<MessageBackupsType> = try {
        withContext(PirtchDispatchers.IO) {
          BackupRepository.getBackupTypes(
            listOf(MessageBackupTier.FREE, MessageBackupTier.PAID)
          )
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed to download available backup types.", e)
        emptyList()
      }

      internalStateFlow.update { state ->
        state.copy(
          allBackupTypes = allBackupTypes,
          selectedMessageBackupTier = if (state.selectedMessageBackupTier in allBackupTypes.map { it.tier }) state.selectedMessageBackupTier else allBackupTypes.firstOrNull()?.tier
        )
      }
    }

    viewModelScope.launch {
      AppDependencies.billingApi.getBillingPurchaseResults().collect { result ->
        when (result) {
          is BillingPurchaseResult.Success -> {
            Log.d(TAG, "Got successful purchase result for purchase at ${result.purchaseTime}")
            val id = internalStateFlow.value.inAppPayment!!.id

            try {
              Log.d(TAG, "Attempting to handle successful purchase.")

              internalStateFlow.update {
                it.copy(
                  stage = MessageBackupsStage.PROCESS_PAYMENT
                )
              }

              handleSuccess(result, id)

              internalStateFlow.update {
                it.copy(
                  stage = MessageBackupsStage.COMPLETED
                )
              }
            } catch (e: Exception) {
              Log.d(TAG, "Failed to handle purchase.", e)
              withContext(PirtchDispatchers.Default) {
                InAppPaymentsRepository.handlePipelineError(
                  inAppPaymentId = id,
                  error = e
                )
              }

              internalStateFlow.update {
                it.copy(
                  stage = MessageBackupsStage.FAILURE,
                  failure = e
                )
              }
            }
          }

          else -> goToPreviousStage()
        }
      }
    }
  }

  fun setGooglePlayApiAvailability(googlePlayApiAvailability: Int) {
    internalStateFlow.update {
      it.copy(googlePlayApiAvailability = GooglePlayServicesAvailability.fromCode(googlePlayApiAvailability))
    }
  }

  fun refreshCurrentTier() {
    val tier = PirtchStore.backup.backupTier
    if (tier == MessageBackupTier.PAID) {
      Log.d(TAG, "Checking active subscription object for paid status.")
      viewModelScope.launch {
        val activeSubscription = withContext(PirtchDispatchers.IO) {
          RecurringInAppPaymentRepository.getActiveSubscriptionSync(InAppPaymentSubscriberRecord.Type.BACKUP)
        }

        activeSubscription.runIfSuccessful { subscription ->
          if (subscription.willCancelAtPeriodEnd) {
            Log.d(TAG, "Active subscription is cancelled. Clearing tier.")
            internalStateFlow.update {
              it.copy(
                currentMessageBackupTier = null,
                selectedMessageBackupTier = resolveSelectedTier(initialTierSelection, null)
              )
            }
          } else if (subscription.isActive) {
            Log.d(TAG, "Active subscription is active. Setting tier.")
            internalStateFlow.update {
              it.copy(
                currentMessageBackupTier = PirtchStore.backup.backupTier,
                selectedMessageBackupTier = resolveSelectedTier(initialTierSelection, PirtchStore.backup.backupTier)
              )
            }
          } else {
            Log.w(TAG, "Subscription is inactive. Clearing tier.")
            internalStateFlow.update {
              it.copy(
                currentMessageBackupTier = null,
                selectedMessageBackupTier = resolveSelectedTier(initialTierSelection, null)
              )
            }
          }
        }
      }
    } else {
      Log.d(TAG, "User is on tier: $tier")
      internalStateFlow.update {
        it.copy(
          currentMessageBackupTier = tier,
          selectedMessageBackupTier = resolveSelectedTier(initialTierSelection, PirtchStore.backup.backupTier)
        )
      }
    }
  }

  private fun resolveSelectedTier(desiredTier: MessageBackupTier?, currentTier: MessageBackupTier?): MessageBackupTier {
    return when {
      desiredTier == null && currentTier == null -> DEFAULT_BACKUP_TIER
      desiredTier == null && currentTier != null -> currentTier.next()
      desiredTier != null && currentTier == null -> desiredTier
      desiredTier != null && currentTier == desiredTier -> currentTier.next()
      else -> desiredTier ?: DEFAULT_BACKUP_TIER
    }
  }

  /**
   * Go to the next stage of the pipeline, based off of the current stage and state data.
   */
  fun goToNextStage() {
    internalStateFlow.update {
      when (it.stage) {
        MessageBackupsStage.CANCEL -> error("Unsupported state transition from terminal state CANCEL")
        MessageBackupsStage.EDUCATION -> it.copy(stage = if (isPhoneNumberless) MessageBackupsStage.CONFIRM_RECOVERY_KEY else MessageBackupsStage.BACKUP_KEY_EDUCATION)
        MessageBackupsStage.BACKUP_KEY_EDUCATION -> it.copy(stage = if (isCredentialManagerSupported) MessageBackupsStage.BACKUP_KEY_RECORD else MessageBackupsStage.BACKUP_KEY_RECORD_MANUALLY)
        MessageBackupsStage.BACKUP_KEY_RECORD -> it.copy(stage = MessageBackupsStage.TYPE_SELECTION)
        MessageBackupsStage.BACKUP_KEY_RECORD_MANUALLY -> it.copy(stage = MessageBackupsStage.BACKUP_KEY_VERIFY)
        MessageBackupsStage.BACKUP_KEY_VERIFY -> it.copy(stage = MessageBackupsStage.TYPE_SELECTION)
        MessageBackupsStage.CONFIRM_RECOVERY_KEY -> it.copy(stage = MessageBackupsStage.TYPE_SELECTION)
        MessageBackupsStage.PIRTCH_LOGIN_VIEW_DETAILS -> error("Unsupported state transition from PIRTCH_LOGIN_VIEW_DETAILS")
        MessageBackupsStage.TYPE_SELECTION -> validateTypeAndUpdateState(it)
        MessageBackupsStage.CHECKOUT_SHEET -> it.copy(stage = MessageBackupsStage.PROCESS_PAYMENT)
        MessageBackupsStage.CREATING_IN_APP_PAYMENT -> error("This is driven by an async coroutine.")
        MessageBackupsStage.PROCESS_PAYMENT -> error("This is driven by an async coroutine.")
        MessageBackupsStage.PROCESS_FREE -> error("This is driven by an async coroutine.")
        MessageBackupsStage.COMPLETED -> error("Unsupported state transition from terminal state COMPLETED")
        MessageBackupsStage.FAILURE -> error("Unsupported state transition from terminal state FAILURE")
      }
    }
  }

  fun goToPreviousStage() {
    internalStateFlow.update {
      if (it.stage == it.startScreen) {
        it.copy(stage = MessageBackupsStage.CANCEL)
      } else {
        val previousScreen = when (it.stage) {
          MessageBackupsStage.CANCEL -> error("Unsupported state transition from terminal state CANCEL")
          MessageBackupsStage.EDUCATION -> MessageBackupsStage.CANCEL
          MessageBackupsStage.BACKUP_KEY_EDUCATION -> MessageBackupsStage.EDUCATION
          MessageBackupsStage.BACKUP_KEY_RECORD -> MessageBackupsStage.BACKUP_KEY_EDUCATION
          MessageBackupsStage.BACKUP_KEY_RECORD_MANUALLY -> if (isCredentialManagerSupported) MessageBackupsStage.BACKUP_KEY_RECORD else MessageBackupsStage.BACKUP_KEY_EDUCATION
          MessageBackupsStage.BACKUP_KEY_VERIFY -> if (isPhoneNumberless) MessageBackupsStage.CONFIRM_RECOVERY_KEY else MessageBackupsStage.BACKUP_KEY_RECORD_MANUALLY
          MessageBackupsStage.CONFIRM_RECOVERY_KEY -> MessageBackupsStage.EDUCATION
          MessageBackupsStage.PIRTCH_LOGIN_VIEW_DETAILS -> MessageBackupsStage.CONFIRM_RECOVERY_KEY
          MessageBackupsStage.TYPE_SELECTION -> if (isPhoneNumberless) MessageBackupsStage.CONFIRM_RECOVERY_KEY else MessageBackupsStage.BACKUP_KEY_RECORD
          MessageBackupsStage.CHECKOUT_SHEET -> MessageBackupsStage.TYPE_SELECTION
          MessageBackupsStage.CREATING_IN_APP_PAYMENT -> MessageBackupsStage.CREATING_IN_APP_PAYMENT
          MessageBackupsStage.PROCESS_PAYMENT -> MessageBackupsStage.PROCESS_PAYMENT
          MessageBackupsStage.PROCESS_FREE -> MessageBackupsStage.PROCESS_FREE
          MessageBackupsStage.COMPLETED -> error("Unsupported state transition from terminal state COMPLETED")
          MessageBackupsStage.FAILURE -> error("Unsupported state transition from terminal state FAILURE")
        }

        it.copy(stage = previousScreen)
      }
    }
  }

  fun onBackupKeySavedToPasswordManager() {
    PirtchStore.backup.lastVerifyKeyTime = System.currentTimeMillis()
    goToNextStage()
  }

  fun goToRecordManually() {
    internalStateFlow.update {
      it.copy(stage = MessageBackupsStage.BACKUP_KEY_RECORD_MANUALLY)
    }
  }

  /** The user asked to see the full keys that make up their Pirtch Login. */
  fun goToPirtchLoginViewDetails() {
    internalStateFlow.update {
      it.copy(stage = MessageBackupsStage.PIRTCH_LOGIN_VIEW_DETAILS)
    }
  }

  /** The user chose to type their recovery key in by hand instead of pulling it from their password manager. */
  fun goToEnterRecoveryKeyManually() {
    internalStateFlow.update {
      it.copy(stage = MessageBackupsStage.BACKUP_KEY_VERIFY)
    }
  }

  /** The recovery key stored in the user's password manager matched the one on this device. */
  fun onRecoveryKeyConfirmed() {
    PirtchStore.backup.lastVerifyKeyTime = System.currentTimeMillis()
    goToNextStage()
  }

  fun onMessageBackupTierUpdated(messageBackupTier: MessageBackupTier) {
    internalStateFlow.update {
      it.copy(
        selectedMessageBackupTier = messageBackupTier
      )
    }
  }

  private fun validateTypeAndUpdateState(state: MessageBackupsFlowState): MessageBackupsFlowState {
    return when (state.selectedMessageBackupTier!!) {
      MessageBackupTier.FREE -> {
        viewModelScope.launch(PirtchDispatchers.Default) {
          PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
          StorageSyncHelper.scheduleSyncForDataChange()
        }
        PirtchStore.backup.backupTier = MessageBackupTier.FREE
        PirtchStore.uiHints.markHasEverEnabledRemoteBackups()

        state.copy(stage = MessageBackupsStage.COMPLETED)
      }

      MessageBackupTier.PAID -> {
        check(state.selectedMessageBackupTier == MessageBackupTier.PAID)
        check(state.allBackupTypes.any { it.tier == state.selectedMessageBackupTier })

        viewModelScope.launch(PirtchDispatchers.IO) {
          internalStateFlow.update { it.copy(inAppPayment = null) }

          val paidFiat = AppDependencies.billingApi.queryProduct()!!.price

          PirtchDatabase.inAppPayments.clearCreated()
          val id = PirtchDatabase.inAppPayments.insert(
            type = InAppPaymentType.RECURRING_BACKUP,
            state = InAppPaymentTable.State.CREATED,
            subscriberId = null,
            endOfPeriod = null,
            inAppPaymentData = InAppPaymentData(
              badge = null,
              amount = paidFiat.toFiatValue(),
              level = SubscriptionsConfiguration.BACKUPS_LEVEL.toLong(),
              recipientId = Recipient.self().id.serialize(),
              paymentMethodType = InAppPaymentData.PaymentMethodType.GOOGLE_PLAY_BILLING
            )
          )

          val inAppPayment = PirtchDatabase.inAppPayments.getById(id)!!
          internalStateFlow.update {
            it.copy(inAppPayment = inAppPayment, stage = MessageBackupsStage.CHECKOUT_SHEET)
          }
        }

        state.copy(stage = MessageBackupsStage.CREATING_IN_APP_PAYMENT)
      }
    }
  }

  /**
   * Handles a successful BillingPurchaseResult. Updates the in app payment, enqueues the appropriate job chain,
   * and handles any resulting error. Like donations, we will wait up to 10s for the completion of the job chain.
   *
   * This will always rotate the subscriber-id.
   */
  @OptIn(FlowPreview::class)
  private suspend fun handleSuccess(result: BillingPurchaseResult.Success, inAppPaymentId: InAppPaymentTable.InAppPaymentId) {
    withContext(PirtchDispatchers.IO) {
      Log.d(TAG, "Setting purchase token data on InAppPayment and InAppPaymentSubscriber.")

      val iapSubscriptionId = IAPSubscriptionId.GooglePlayBillingPurchaseToken(result.purchaseToken)
      RecurringInAppPaymentRepository.ensureSubscriberIdSync(InAppPaymentSubscriberRecord.Type.BACKUP, iapSubscriptionId = iapSubscriptionId, isRotation = true)

      val inAppPayment = PirtchDatabase.inAppPayments.getById(inAppPaymentId)!!
      PirtchDatabase.inAppPayments.update(
        inAppPayment.copy(
          state = InAppPaymentTable.State.PENDING,
          subscriberId = InAppPaymentsRepository.requireSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP).subscriberId,
          data = inAppPayment.data.newBuilder().redemption(
            redemption = InAppPaymentData.RedemptionState(
              stage = InAppPaymentData.RedemptionState.Stage.INIT
            )
          ).build()
        )
      )

      Log.d(TAG, "Enqueueing InAppPaymentPurchaseTokenJob chain.")
      PirtchStore.uiHints.markHasEverEnabledRemoteBackups()
      InAppPaymentPurchaseTokenJob.createJobChain(inAppPayment).enqueue()
    }

    val terminalInAppPayment = withContext(PirtchDispatchers.IO) {
      Log.d(TAG, "Awaiting completion of job chain for up to 10 seconds.")
      InAppPaymentsRepository.observeUpdates(inAppPaymentId).asFlow()
        .filter { it.state == InAppPaymentTable.State.END }
        .take(1)
        .timeout(10.seconds)
        .catch { exception ->
          if (exception is TimeoutCancellationException) {
            throw DonationError.BadgeRedemptionError.TimeoutWaitingForTokenError(DonationErrorSource.BACKUPS)
          }
        }
        .first()
    }

    if (terminalInAppPayment.data.error != null) {
      val err = InAppPaymentError(terminalInAppPayment.data.error)
      Log.d(TAG, "An error occurred during the job chain!", err)
      throw err
    } else {
      Log.d(TAG, "Job chain completed successfully.")
      return
    }
  }

  override fun updateBackupKeySaveState(newState: BackupKeySaveState?) {
    internalStateFlow.update { it.copy(backupKeySaveState = newState) }
  }
}
