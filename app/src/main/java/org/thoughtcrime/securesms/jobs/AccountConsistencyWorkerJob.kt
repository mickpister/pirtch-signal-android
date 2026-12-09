package org.thoughtcrime.securesms.jobs

import org.pirtch.core.util.Base64
import org.pirtch.core.util.logging.Log
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobmanager.Job
import org.thoughtcrime.securesms.jobmanager.impl.NetworkConstraint
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.ProfileUtil
import org.whispersystems.pirtchservice.api.profiles.PirtchServiceProfile
import java.io.IOException
import kotlin.time.Duration.Companion.days

/**
 * The worker job for [org.thoughtcrime.securesms.migrations.AccountConsistencyMigrationJob].
 */
class AccountConsistencyWorkerJob private constructor(parameters: Parameters) : BaseJob(parameters) {

  companion object {
    private val TAG = Log.tag(AccountConsistencyWorkerJob::class.java)

    const val KEY = "AccountConsistencyWorkerJob"

    @JvmStatic
    fun enqueueIfNecessary() {
      if (PirtchStore.account.isPrimaryDevice && System.currentTimeMillis() - PirtchStore.misc.lastConsistencyCheckTime > 3.days.inWholeMilliseconds) {
        AppDependencies.jobManager.add(AccountConsistencyWorkerJob())
      }
    }
  }

  constructor() : this(
    Parameters.Builder()
      .setMaxInstancesForFactory(1)
      .addConstraint(NetworkConstraint.KEY)
      .setMaxAttempts(Parameters.UNLIMITED)
      .setLifespan(30.days.inWholeMilliseconds)
      .build()
  )

  override fun serialize(): ByteArray? = null

  override fun getFactoryKey(): String = KEY

  override fun onFailure() = Unit

  override fun onRun() {
    if (!PirtchStore.account.hasAciIdentityKey()) {
      Log.i(TAG, "No identity set yet, skipping.")
      return
    }

    if (!PirtchStore.account.isRegistered || PirtchStore.account.aci == null) {
      Log.i(TAG, "Not yet registered, skipping.")
      return
    }

    if (PirtchStore.account.isLinkedDevice) {
      Log.i(TAG, "Linked device, skipping.")
      return
    }

    val aciProfile: PirtchServiceProfile = ProfileUtil.retrieveProfileSync(context, Recipient.self(), PirtchServiceProfile.RequestType.PROFILE, false).profile
    val encodedAciPublicKey = Base64.encodeWithPadding(PirtchStore.account.aciIdentityKey.publicKey.serialize())

    if (aciProfile.identityKey != encodedAciPublicKey) {
      Log.w(TAG, "ACI identity key on profile differed from the one we have locally! Marking ourselves unregistered.")

      markUnregistered()

      PirtchStore.misc.lastConsistencyCheckTime = System.currentTimeMillis()
      return
    }

    if (PirtchStore.account.pni == null) {
      Log.i(TAG, "Phonenumberless account, skipping the rest.")
      PirtchStore.misc.lastConsistencyCheckTime = System.currentTimeMillis()
      return
    }

    val pniProfile: PirtchServiceProfile = ProfileUtil.retrieveProfileSync(PirtchStore.account.pni!!, PirtchServiceProfile.RequestType.PROFILE).profile
    val encodedPniPublicKey = Base64.encodeWithPadding(PirtchStore.account.pniIdentityKey.publicKey.serialize())

    if (pniProfile.identityKey != encodedPniPublicKey) {
      Log.w(TAG, "PNI identity key on profile differed from the one we have locally! Marking ourselves unregistered.")

      markUnregistered()

      PirtchStore.misc.lastConsistencyCheckTime = System.currentTimeMillis()
      return
    }

    Log.i(TAG, "Everything matched.")

    PirtchStore.misc.lastConsistencyCheckTime = System.currentTimeMillis()
  }

  /** Marks the account unregistered so the user is prompted to re-register. */
  private fun markUnregistered() {
    PirtchStore.account.setRegistered(false)
    PirtchStore.registration.clearRegistrationComplete()
    PirtchStore.registration.hasUploadedProfile = false
  }

  override fun onShouldRetry(e: Exception): Boolean {
    return e is IOException
  }

  class Factory : Job.Factory<AccountConsistencyWorkerJob> {
    override fun create(parameters: Parameters, serializedData: ByteArray?): AccountConsistencyWorkerJob {
      return AccountConsistencyWorkerJob(parameters)
    }
  }
}
