/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.jobs

import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.money.FiatMoney
import org.pirtch.donations.InAppPaymentType
import org.thoughtcrime.securesms.backup.DeletionState
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.components.settings.app.subscription.DonationSerializationHelper.toFiatValue
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository
import org.thoughtcrime.securesms.components.settings.app.subscription.RecurringInAppPaymentRepository
import org.thoughtcrime.securesms.database.InAppPaymentTable
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.database.model.databaseprotos.InAppPaymentData
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.CoroutineJob
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.whispersystems.pirtchservice.internal.push.SubscriptionsConfiguration
import java.math.BigDecimal
import java.util.Currency
import kotlin.concurrent.withLock

/**
 * Runs after registration to make sure we are on the backup level we expect on this device.
 */
class PostRegistrationBackupRedemptionJob : CoroutineJob {

  companion object {
    private val TAG = Log.tag(PostRegistrationBackupRedemptionJob::class)
    const val KEY = "PostRestoreBackupRedemptionJob"
  }

  constructor() : super(
    Parameters.Builder()
      .setQueue(InAppPaymentsRepository.getRecurringJobQueueKey(InAppPaymentType.RECURRING_BACKUP))
      .addConstraint(NetworkConstraint.KEY)
      .setMaxAttempts(Parameters.UNLIMITED)
      .setLifespan(Parameters.IMMORTAL)
      .build()
  )

  constructor(parameters: Parameters) : super(parameters)

  override fun serialize(): ByteArray? = null

  override fun getFactoryKey(): String = KEY

  override suspend fun doRun(): Result {
    if (!PirtchStore.account.isRegistered) {
      info("User is not registered. Exiting.")
      return Result.success()
    }

    if (PirtchStore.account.isLinkedDevice) {
      info("Linked device. Exiting.")
      return Result.success()
    }

    if (PirtchStore.backup.deletionState != DeletionState.NONE) {
      info("User is in the process of or has delete their backup. Exiting.")
      return Result.success()
    }

    if (PirtchStore.backup.backupTier != MessageBackupTier.PAID) {
      info("Paid backups are not enabled on this device. Exiting.")
      return Result.success()
    }

    if (PirtchStore.backup.backupTierInternalOverride != null) {
      info("User has internal override set for backup version. Exiting.")
      return Result.success()
    }

    if (PirtchDatabase.inAppPayments.hasPendingBackupRedemption()) {
      info("User has a pending backup redemption. Retrying later.")
      return Result.retry(defaultBackoff())
    }

    val subscriber = InAppPaymentsRepository.getSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP)
    if (subscriber == null) {
      info("No subscriber information was available in the database. Exiting.")
      return Result.success()
    }

    info("Attempting to grab price information for records...")
    val subscription = RecurringInAppPaymentRepository.getActiveSubscriptionSync(InAppPaymentSubscriberRecord.Type.BACKUP).successOrNull()?.activeSubscription

    val emptyPrice = FiatMoney(BigDecimal.ZERO, PirtchStore.inAppPayments.getOneTimeCurrency())
    val price: FiatMoney = if (subscription != null) {
      FiatMoney.fromPirtchNetworkAmount(subscription.amount, Currency.getInstance(subscription.currency))
    } else if (AppDependencies.billingApi.getApiAvailability().isSuccess) {
      AppDependencies.billingApi.queryProduct()?.price ?: emptyPrice
    } else {
      emptyPrice
    }

    if (price == emptyPrice) {
      warning("Could not resolve price, using empty price.")
    }

    InAppPaymentSubscriberRecord.Type.BACKUP.lock.withLock {
      if (PirtchDatabase.inAppPayments.hasPendingBackupRedemption()) {
        warning("Backup is already pending redemption. Exiting.")
        return Result.success()
      }

      info("Creating a pending payment...")
      val id = PirtchDatabase.inAppPayments.insert(
        type = InAppPaymentType.RECURRING_BACKUP,
        state = InAppPaymentTable.State.PENDING,
        subscriberId = InAppPaymentsRepository.requireSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP).subscriberId,
        endOfPeriod = null,
        inAppPaymentData = InAppPaymentData(
          badge = null,
          amount = price.toFiatValue(),
          level = SubscriptionsConfiguration.BACKUPS_LEVEL.toLong(),
          recipientId = Recipient.self().id.serialize(),
          paymentMethodType = InAppPaymentData.PaymentMethodType.GOOGLE_PLAY_BILLING,
          redemption = InAppPaymentData.RedemptionState(
            stage = InAppPaymentData.RedemptionState.Stage.INIT
          )
        )
      )

      info("Submitting job chain.")
      InAppPaymentPurchaseTokenJob.createJobChain(
        inAppPayment = PirtchDatabase.inAppPayments.getById(id)!!
      ).enqueue()
    }

    return Result.success()
  }

  override fun onFailure() = Unit

  private fun info(message: String, throwable: Throwable? = null) {
    Log.i(TAG, message, throwable, true)
  }

  private fun warning(message: String, throwable: Throwable? = null) {
    Log.w(TAG, message, throwable, true)
  }

  class Factory : Job.Factory<PostRegistrationBackupRedemptionJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): PostRegistrationBackupRedemptionJob {
      return PostRegistrationBackupRedemptionJob(parameters)
    }
  }
}
