/*
 * Copyright 2025 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.jobs

import android.app.Application
import assertk.assertThat
import assertk.assertions.isTrue
import io.mockk.every
import io.mockk.verify
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.pirtch.core.util.logging.Log
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsTestRule
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.testutil.MockAppDependenciesRule
import org.thoughtcrime.securesms.testutil.MockPirtchStoreRule
import org.thoughtcrime.securesms.testutil.SystemOutLogger
import org.whispersystems.pirtchservice.api.subscriptions.ActiveSubscription
import org.whispersystems.pirtchservice.api.subscriptions.ActiveSubscription.ChargeFailure
import org.whispersystems.pirtchservice.api.subscriptions.SubscriberId
import org.whispersystems.pirtchservice.internal.EmptyResponse
import org.whispersystems.pirtchservice.internal.ServiceResponse

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class InAppPaymentKeepAliveJobTest {

  @get:Rule
  val mockPirtchStore = MockPirtchStoreRule()

  @get:Rule
  val appDependencies = MockAppDependenciesRule()

  @get:Rule
  val inAppPaymentsTestRule = InAppPaymentsTestRule()

  @Before
  fun setUp() {
    Log.initialize(SystemOutLogger())

    every { mockPirtchStore.account.isRegistered } returns true
    every { mockPirtchStore.account.isLinkedDevice } returns false

    every { PirtchDatabase.inAppPayments.getOldPendingPayments(any()) } returns emptyList()
    every { PirtchDatabase.inAppPayments.hasPrePendingRecurringTransaction(any()) } returns false

    val subscriber = InAppPaymentSubscriberRecord(
      subscriberId = SubscriberId.generate(),
      currency = java.util.Currency.getInstance("USD"),
      type = InAppPaymentSubscriberRecord.Type.DONATION,
      requiresCancel = false,
      paymentMethodType = org.thoughtcrime.securesms.database.model.databaseprotos.InAppPaymentData.PaymentMethodType.CARD,
      iapSubscriptionId = null
    )
    every { InAppPaymentsRepository.getSubscriber(InAppPaymentSubscriberRecord.Type.DONATION) } returns subscriber

    every { AppDependencies.donationsService.putSubscription(any()) } returns ServiceResponse(200, "", EmptyResponse.INSTANCE, null, null)
  }

  @Test
  fun `Given an unregistered local user, when I run, then I expect skip`() {
    every { mockPirtchStore.account.isRegistered } returns false

    val job = InAppPaymentKeepAliveJob.create(InAppPaymentSubscriberRecord.Type.DONATION)

    val result = job.run()

    assertThat(result.isSuccess).isTrue()
  }

  @Test
  fun `Given a canceled subscription, when I run, then I write cancellation and return early`() {
    val activeSubscription = inAppPaymentsTestRule.createActiveSubscription(
      status = "canceled",
      isActive = false
    )
    inAppPaymentsTestRule.initializeActiveSubscriptionMock(activeSubscription = activeSubscription)
    every { InAppPaymentsRepository.updateInAppPaymentWithCancelation(any(), any()) } returns Unit

    val job = InAppPaymentKeepAliveJob.create(InAppPaymentSubscriberRecord.Type.DONATION)
    val result = job.run()

    assertThat(result.isSuccess).isTrue()
    verify(exactly = 1) { InAppPaymentsRepository.updateInAppPaymentWithCancelation(activeSubscription, InAppPaymentSubscriberRecord.Type.DONATION) }
  }

  @Test
  fun `Given no subscription on the server, when I run, then I write cancellation and return early`() {
    inAppPaymentsTestRule.initializeActiveSubscriptionMock(activeSubscription = ActiveSubscription(null, null))
    every { InAppPaymentsRepository.updateInAppPaymentWithLapsedSubscription(any()) } returns Unit

    val job = InAppPaymentKeepAliveJob.create(InAppPaymentSubscriberRecord.Type.DONATION)
    val result = job.run()

    assertThat(result.isSuccess).isTrue()
    verify(exactly = 1) { InAppPaymentsRepository.updateInAppPaymentWithLapsedSubscription(InAppPaymentSubscriberRecord.Type.DONATION) }
  }

  @Test
  fun `Given no subscription on the server for a backup subscriber, when I run, then I do not write cancellation`() {
    val backupSubscriber = InAppPaymentSubscriberRecord(
      subscriberId = SubscriberId.generate(),
      currency = java.util.Currency.getInstance("USD"),
      type = InAppPaymentSubscriberRecord.Type.BACKUP,
      requiresCancel = false,
      paymentMethodType = org.thoughtcrime.securesms.database.model.databaseprotos.InAppPaymentData.PaymentMethodType.CARD,
      iapSubscriptionId = null
    )
    every { InAppPaymentsRepository.getSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP) } returns backupSubscriber
    inAppPaymentsTestRule.initializeActiveSubscriptionMock(activeSubscription = ActiveSubscription(null, null))
    every { InAppPaymentsRepository.updateInAppPaymentWithLapsedSubscription(any()) } returns Unit

    val job = InAppPaymentKeepAliveJob.create(InAppPaymentSubscriberRecord.Type.BACKUP)
    job.run()

    verify(exactly = 0) { InAppPaymentsRepository.updateInAppPaymentWithLapsedSubscription(any()) }
  }

  @Test
  fun `Given a past-due subscription with charge failure, when I run, then I do not write cancellation`() {
    val chargeFailure = ChargeFailure("test", "", "", "", "")
    val activeSubscription = inAppPaymentsTestRule.createActiveSubscription(
      status = "past_due",
      isActive = false,
      chargeFailure = chargeFailure
    )
    inAppPaymentsTestRule.initializeActiveSubscriptionMock(activeSubscription = activeSubscription)
    every { InAppPaymentsRepository.updateInAppPaymentWithCancelation(any(), any()) } returns Unit

    val job = InAppPaymentKeepAliveJob.create(InAppPaymentSubscriberRecord.Type.DONATION)
    job.run()

    verify(exactly = 0) { InAppPaymentsRepository.updateInAppPaymentWithCancelation(any(), any()) }
  }
}
