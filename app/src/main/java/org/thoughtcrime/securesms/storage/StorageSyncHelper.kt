package org.thoughtcrime.securesms.storage

import androidx.annotation.VisibleForTesting
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.pirtch.core.database.SqlUtil
import org.pirtch.core.util.Base64.encodeWithPadding
import org.pirtch.core.util.Util
import org.pirtch.core.util.UuidUtil
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.toByteArray
import org.pirtch.storage.keyvalue.PhoneNumberPrivacyValues.PhoneNumberDiscoverabilityMode
import org.signal.libsignal.net.KeyTransparency
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository.getSubscriber
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository.isUserManuallyCancelled
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository.setSubscriber
import org.thoughtcrime.securesms.database.NotificationProfileTables
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.database.model.KeyTransparencyStore
import org.thoughtcrime.securesms.database.model.RecipientRecord
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.dependencies.KeyTransparencyApi
import org.thoughtcrime.securesms.jobs.BackupTierDowngradeCheckJob
import org.thoughtcrime.securesms.jobs.RefreshAttributesJob
import org.thoughtcrime.securesms.jobs.RetrieveProfileAvatarJob
import org.thoughtcrime.securesms.jobs.StorageSyncJob
import org.thoughtcrime.securesms.keyvalue.AccountValues
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.keyvalue.SettingsValues
import org.thoughtcrime.securesms.keyvalue.reactions
import org.thoughtcrime.securesms.notifications.profiles.NotificationProfileId
import org.thoughtcrime.securesms.payments.Entropy
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.recipients.Recipient.Companion.self
import org.whispersystems.pirtchservice.api.push.UsernameLinkComponents
import org.whispersystems.pirtchservice.api.storage.PirtchAccountRecord
import org.whispersystems.pirtchservice.api.storage.PirtchContactRecord
import org.whispersystems.pirtchservice.api.storage.PirtchStorageManifest
import org.whispersystems.pirtchservice.api.storage.PirtchStorageRecord
import org.whispersystems.pirtchservice.api.storage.StorageId
import org.whispersystems.pirtchservice.api.storage.safeSetBackupsSubscriber
import org.whispersystems.pirtchservice.api.storage.safeSetPayments
import org.whispersystems.pirtchservice.api.storage.safeSetSubscriber
import org.whispersystems.pirtchservice.api.storage.toPirtchAccountRecord
import org.whispersystems.pirtchservice.api.storage.toPirtchStorageRecord
import org.whispersystems.pirtchservice.internal.storage.protos.AccountRecord
import org.whispersystems.pirtchservice.internal.storage.protos.OptionalBool
import java.util.Optional
import java.util.concurrent.TimeUnit

object StorageSyncHelper {
  private val TAG = Log.tag(StorageSyncHelper::class.java)

  val KEY_GENERATOR: StorageKeyGenerator = StorageKeyGenerator { Util.getSecretBytes(16) }

  private var keyGenerator = KEY_GENERATOR

  private val REFRESH_INTERVAL = TimeUnit.DAYS.toMillis(1)

  /**
   * Given a list of all the local and remote keys you know about, this will return a result telling
   * you which keys are exclusively remote and which are exclusively local.
   *
   * @param remoteIds All remote keys available.
   * @param localIds  All local keys available.
   * @return An object describing which keys are exclusive to the remote data set and which keys are
   * exclusive to the local data set.
   */
  @JvmStatic
  fun findIdDifference(
    remoteIds: Collection<StorageId>,
    localIds: Collection<StorageId>
  ): IdDifferenceResult {
    val remoteByRawId: Map<String, StorageId> = remoteIds.associateBy { encodeWithPadding(it.raw) }
    val localByRawId: Map<String, StorageId> = localIds.associateBy { encodeWithPadding(it.raw) }

    var hasTypeMismatch = remoteByRawId.size != remoteIds.size || localByRawId.size != localIds.size

    val remoteOnlyRawIds: MutableSet<String> = (remoteByRawId.keys - localByRawId.keys).toMutableSet()
    val localOnlyRawIds: MutableSet<String> = (localByRawId.keys - remoteByRawId.keys).toMutableSet()
    val sharedRawIds: Set<String> = localByRawId.keys.intersect(remoteByRawId.keys)

    for (rawId in sharedRawIds) {
      val remote = remoteByRawId[rawId]!!
      val local = localByRawId[rawId]!!

      if (remote.type != local.type) {
        remoteOnlyRawIds.remove(rawId)
        localOnlyRawIds.remove(rawId)
        hasTypeMismatch = true
        Log.w(TAG, "Remote type ${remote.type} did not match local type ${local.type}!")
      }
    }

    val remoteOnlyKeys = remoteOnlyRawIds.mapNotNull { remoteByRawId[it] }
    val localOnlyKeys = localOnlyRawIds.mapNotNull { localByRawId[it] }

    return IdDifferenceResult(remoteOnlyKeys, localOnlyKeys, hasTypeMismatch)
  }

  @JvmStatic
  fun generateKey(): ByteArray {
    return keyGenerator.generate()
  }

  @JvmStatic
  @VisibleForTesting
  fun setTestKeyGenerator(testKeyGenerator: StorageKeyGenerator?) {
    keyGenerator = testKeyGenerator ?: KEY_GENERATOR
  }

  @JvmStatic
  fun profileKeyChanged(update: StorageRecordUpdate<PirtchContactRecord>): Boolean {
    return update.old.proto.profileKey != update.new.proto.profileKey
  }

  /**
   * Iff successfully written records carried the expected rotation, clears the content.
   */
  @JvmStatic
  fun clearRotatedProfileKeyIfSynced(written: List<PirtchStorageRecord>) {
    val rotated = PirtchStore.account.notSyncedRotatedSelfProfileKey ?: return

    if (written.any { it.proto.account?.profileKey?.toByteArray().contentEquals(rotated) }) {
      Log.i(TAG, "Published our rotated profile key.")
      PirtchStore.account.notSyncedRotatedSelfProfileKey = null
    }
  }

  @JvmStatic
  fun buildAccountRecord(self: Recipient): PirtchStorageRecord {
    var self = self
    var selfRecord: RecipientRecord? = PirtchDatabase.recipients.getRecordForSync(self.id)
    val pinned: List<RecipientRecord> = PirtchDatabase.threads.getPinnedRecipientIds()
      .mapNotNull { PirtchDatabase.recipients.getRecordForSync(it) }

    val storyViewReceiptsState = if (PirtchStore.story.viewedReceiptsEnabled) {
      OptionalBool.ENABLED
    } else {
      OptionalBool.DISABLED
    }

    if (self.storageId == null || (selfRecord != null && selfRecord.storageId == null)) {
      Log.w(TAG, "[buildAccountRecord] No storageId for self or record! Generating. (Self: ${self.storageId != null}, Record: ${selfRecord?.storageId != null})")
      PirtchDatabase.recipients.updateStorageId(self.id, generateKey())
      self = self().fresh()
      selfRecord = PirtchDatabase.recipients.getRecordForSync(self.id)
    }

    if (selfRecord == null) {
      Log.w(TAG, "[buildAccountRecord] Could not find a RecipientRecord for ourselves! ID: ${self.id}")
    } else if (!selfRecord.storageId.contentEquals(self.storageId)) {
      Log.w(TAG, "[buildAccountRecord] StorageId on RecipientRecord did not match self! ID: ${self.id}")
    }

    val storageId = selfRecord?.storageId ?: self.storageId

    val releaseChannelRecord: RecipientRecord? = PirtchStore.releaseChannel.releaseChannelRecipientId?.let { PirtchDatabase.recipients.getRecordForSync(it) }

    val accountRecord = PirtchAccountRecord.newBuilder(selfRecord?.syncExtras?.storageProto).apply {
      profileKey = self.profileKey?.toByteString() ?: ByteString.EMPTY
      givenName = self.profileName.givenName
      familyName = self.profileName.familyName
      avatarUrlPath = self.profileAvatar ?: ""
      noteToSelfArchived = selfRecord != null && selfRecord.syncExtras.isArchived
      noteToSelfMarkedUnread = selfRecord != null && selfRecord.syncExtras.isForcedUnread
      typingIndicators = PirtchStore.settings.isTypingIndicatorsEnabled
      readReceipts = PirtchStore.settings.isReadReceiptsEnabled
      sealedSenderIndicators = PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled
      linkPreviews = PirtchStore.settings.isLinkPreviewsEnabled
      unlistedPhoneNumber = PirtchStore.phoneNumberPrivacy.phoneNumberDiscoverabilityMode == PhoneNumberDiscoverabilityMode.NOT_DISCOVERABLE
      phoneNumberSharingMode = StorageSyncModels.localToRemotePhoneNumberSharingMode(PirtchStore.phoneNumberPrivacy.phoneNumberSharingMode)
      pinnedConversations = StorageSyncModels.localToRemotePinnedConversations(pinned)
      preferContactAvatars = PirtchStore.settings.isPreferSystemContactPhotos
      primarySendsSms = false
      universalExpireTimer = PirtchStore.settings.universalExpireTimer
      preferredReactionEmoji = PirtchStore.emoji.reactions
      displayBadgesOnProfile = PirtchStore.inAppPayments.getDisplayBadgesOnProfile()
      subscriptionManuallyCancelled = isUserManuallyCancelled(InAppPaymentSubscriberRecord.Type.DONATION)
      keepMutedChatsArchived = PirtchStore.settings.keepMutedChatsArchived
      hasSetMyStoriesPrivacy = PirtchStore.story.userHasBeenNotifiedAboutStories
      hasViewedOnboardingStory = PirtchStore.story.userHasViewedOnboardingStory
      storiesDisabled = PirtchStore.story.isFeatureDisabled
      storyViewReceiptsEnabled = storyViewReceiptsState
      hasSeenGroupStoryEducationSheet = PirtchStore.story.userHasSeenGroupStoryEducationSheet
      hasCompletedUsernameOnboarding = PirtchStore.uiHints.hasCompletedUsernameOnboarding()
      avatarColor = StorageSyncModels.localToRemoteAvatarColor(self.avatarColor)
      username = PirtchStore.account.username ?: ""
      usernameLink = PirtchStore.account.usernameLink?.let { linkComponents ->
        AccountRecord.UsernameLink(
          entropy = linkComponents.entropy.toByteString(),
          serverId = linkComponents.serverId.toByteArray().toByteString(),
          color = StorageSyncModels.localToRemoteUsernameColor(PirtchStore.misc.usernameQrCodeColorScheme)
        )
      }

      backupTier = when {
        PirtchStore.backup.areBackupsEnabled && PirtchStore.backup.backupTier != null -> PirtchStore.backup.backupTier!!.toBackupLevel()
        PirtchStore.backup.backupTierInternalOverride != null -> PirtchStore.backup.backupTierInternalOverride!!.toBackupLevel()
        else -> null
      }

      notificationProfileManualOverride = getNotificationProfileManualOverride()
      notificationProfileSyncDisabled = PirtchStore.notificationProfile.syncDisabled

      getSubscriber(InAppPaymentSubscriberRecord.Type.DONATION)?.let {
        safeSetSubscriber(it.subscriberId.bytes.toByteString(), it.currency?.currencyCode ?: "")
      }

      getSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP)?.let {
        safeSetBackupsSubscriber(it.subscriberId.bytes.toByteString(), it.iapSubscriptionId)
      }

      safeSetPayments(PirtchStore.payments.mobileCoinPaymentsEnabled(), Optional.ofNullable(PirtchStore.payments.paymentsEntropy).map { obj: Entropy -> obj.bytes }.orElse(null))
      automaticKeyVerificationDisabled = !PirtchStore.settings.automaticVerificationEnabled
      hasSeenAdminDeleteEducationDialog = PirtchStore.uiHints.hasSeenAdminDeleteEducationDialog()

      if (releaseChannelRecord != null) {
        releaseNotesChatArchived = releaseChannelRecord.syncExtras.isArchived == true
        releaseNotesChatMutedUntilTimestamp = releaseChannelRecord.muteUntil
        releaseNotesChatBlocked = releaseChannelRecord.isBlocked == true
        releaseNotesChatMarkedUnread = releaseChannelRecord.syncExtras.isForcedUnread == true
        releaseNotesChatBlockedAt = releaseChannelRecord.blockedAt.takeIf { it != 0L }
      }
      unreadBadgeType = PirtchStore.settings.unreadBadgeType.toRemoteBadgeType()
      includeMutedChatsInBadge = PirtchStore.settings.includeMutedInBadgeCount.toOptionalBool()
      notifyForCallsIfMuted = PirtchStore.settings.allowCallsWhileMuted.toOptionalBool()
      notifyForMentionsIfMuted = PirtchStore.settings.allowMentionsWhileMuted.toOptionalBool()
      notifyForRepliesIfMuted = PirtchStore.settings.allowRepliesWhileMuted.toOptionalBool()
      reactionNotifications = PirtchStore.settings.reactionNotifications.toOptionalBool()
      showUnreadReminders = PirtchStore.settings.unreadReminderEnabled.toOptionalBool()
      notifyWhenContactJoins = PirtchStore.settings.isNotifyWhenContactJoinsPirtch.toOptionalBool()
    }

    return accountRecord.toPirtchAccountRecord(StorageId.forAccount(storageId)).toPirtchStorageRecord()
  }

  private fun getNotificationProfileManualOverride(): AccountRecord.NotificationProfileManualOverride? {
    val profile = PirtchDatabase.notificationProfiles.getProfile(PirtchStore.notificationProfile.manuallyEnabledProfile)
    return if (profile != null && profile.deletedTimestampMs == 0L) {
      Log.i(TAG, "Setting a manually enabled profile ${profile.id}")
      // From [StorageService.proto], end timestamp should be unset if no timespan was chosen in the UI
      val endTimestamp = if (PirtchStore.notificationProfile.manuallyEnabledUntil == Long.MAX_VALUE) 0 else PirtchStore.notificationProfile.manuallyEnabledUntil
      AccountRecord.NotificationProfileManualOverride(
        enabled = AccountRecord.NotificationProfileManualOverride.ManuallyEnabled(
          id = UuidUtil.toByteArray(profile.notificationProfileId.uuid).toByteString(),
          endAtTimestampMs = endTimestamp
        )
      )
    } else if (PirtchStore.notificationProfile.manuallyDisabledAt != 0L) {
      Log.i(TAG, "Setting a manually disabled profile ${PirtchStore.notificationProfile.manuallyDisabledAt}")
      AccountRecord.NotificationProfileManualOverride(
        disabledAtTimestampMs = PirtchStore.notificationProfile.manuallyDisabledAt
      )
    } else {
      null
    }
  }

  @JvmStatic
  fun applyAccountStorageSyncUpdates(self: Recipient, updatedRecord: PirtchAccountRecord, fetchProfile: Boolean) {
    val localRecord = buildAccountRecord(self).let { it.proto.account!!.toPirtchAccountRecord(it.id) }
    applyAccountStorageSyncUpdates(self, StorageRecordUpdate(localRecord, updatedRecord), fetchProfile)
  }

  @JvmStatic
  fun applyAccountStorageSyncUpdates(self: Recipient, update: StorageRecordUpdate<PirtchAccountRecord>, fetchProfile: Boolean) {
    PirtchDatabase.recipients.applyStorageSyncAccountUpdate(update)

    PirtchStore.settings.isReadReceiptsEnabled = update.new.proto.readReceipts
    PirtchStore.settings.isTypingIndicatorsEnabled = update.new.proto.typingIndicators
    PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled = update.new.proto.sealedSenderIndicators
    PirtchStore.settings.isLinkPreviewsEnabled = update.new.proto.linkPreviews
    PirtchStore.phoneNumberPrivacy.phoneNumberDiscoverabilityMode = if (update.new.proto.unlistedPhoneNumber) PhoneNumberDiscoverabilityMode.NOT_DISCOVERABLE else PhoneNumberDiscoverabilityMode.DISCOVERABLE
    PirtchStore.phoneNumberPrivacy.phoneNumberSharingMode = StorageSyncModels.remoteToLocalPhoneNumberSharingMode(update.new.proto.phoneNumberSharingMode)
    PirtchStore.settings.isPreferSystemContactPhotos = update.new.proto.preferContactAvatars
    PirtchStore.payments.setEnabledAndEntropy(update.new.proto.payments?.enabled == true, Entropy.fromBytes(update.new.proto.payments?.entropy?.toByteArray()))
    PirtchStore.settings.universalExpireTimer = update.new.proto.universalExpireTimer
    PirtchStore.emoji.rawReactions = update.new.proto.preferredReactionEmoji
    PirtchStore.inAppPayments.setDisplayBadgesOnProfile(update.new.proto.displayBadgesOnProfile)
    PirtchStore.settings.keepMutedChatsArchived = update.new.proto.keepMutedChatsArchived
    PirtchStore.story.userHasBeenNotifiedAboutStories = update.new.proto.hasSetMyStoriesPrivacy
    PirtchStore.story.userHasViewedOnboardingStory = update.new.proto.hasViewedOnboardingStory
    PirtchStore.story.isFeatureDisabled = update.new.proto.storiesDisabled
    PirtchStore.story.userHasSeenGroupStoryEducationSheet = update.new.proto.hasSeenGroupStoryEducationSheet
    PirtchStore.uiHints.setHasCompletedUsernameOnboarding(update.new.proto.hasCompletedUsernameOnboarding)
    PirtchStore.settings.setUnreadBadgeType(update.new.proto.unreadBadgeType.value)
    update.new.proto.includeMutedChatsInBadge.toBool()?.let { PirtchStore.settings.setIncludeMutedInBadgeCount(it) }
    update.new.proto.notifyForCallsIfMuted.toBool()?.let { PirtchStore.settings.allowCallsWhileMuted = it }
    update.new.proto.notifyForMentionsIfMuted.toBool()?.let { PirtchStore.settings.allowMentionsWhileMuted = it }
    update.new.proto.notifyForRepliesIfMuted.toBool()?.let { PirtchStore.settings.allowRepliesWhileMuted = it }
    update.new.proto.reactionNotifications.toBool()?.let { PirtchStore.settings.reactionNotifications = it }
    update.new.proto.showUnreadReminders.toBool()?.let { PirtchStore.settings.unreadReminderEnabled = it }
    update.new.proto.notifyWhenContactJoins.toBool()?.let { PirtchStore.settings.isNotifyWhenContactJoinsPirtch = it }

    if (update.new.proto.unlistedPhoneNumber != update.old.proto.unlistedPhoneNumber && PirtchStore.account.isPrimaryDevice) {
      Log.i(TAG, "Phone number discoverability changed via storage service. Refreshing attributes to push the change to the server.")
      AppDependencies.jobManager.add(RefreshAttributesJob())
    }

    if (PirtchStore.settings.automaticVerificationEnabled && update.new.proto.automaticKeyVerificationDisabled) {
      PirtchDatabase.recipients.clearAllKeyTransparencyData()
    }
    PirtchStore.settings.automaticVerificationEnabled = !update.new.proto.automaticKeyVerificationDisabled

    if (update.new.proto.hasSeenAdminDeleteEducationDialog) {
      PirtchStore.uiHints.setHasSeenAdminDeleteEducationDialog()
    }

    if (update.new.proto.storyViewReceiptsEnabled == OptionalBool.UNSET) {
      PirtchStore.story.viewedReceiptsEnabled = update.new.proto.readReceipts
    } else {
      PirtchStore.story.viewedReceiptsEnabled = update.new.proto.storyViewReceiptsEnabled == OptionalBool.ENABLED
    }

    val remoteSubscriber = StorageSyncModels.remoteToLocalDonorSubscriber(update.new.proto.subscriberId, update.new.proto.subscriberCurrencyCode)
    if (remoteSubscriber != null) {
      setSubscriber(remoteSubscriber)
    }

    val remoteBackupsSubscriber = StorageSyncModels.remoteToLocalBackupSubscriber(update.new.proto.backupSubscriberData)
    if (remoteBackupsSubscriber != null) {
      setSubscriber(remoteBackupsSubscriber)
    }

    if (PirtchStore.account.isLinkedDevice) {
      val remoteBackupTier = MessageBackupTier.fromBackupLevel(update.new.proto.backupTier)
      val localBackupTier = PirtchStore.backup.backupTier

      if (remoteBackupTier != localBackupTier) {
        if (isBackupTierDowngrade(from = localBackupTier, to = remoteBackupTier)) {
          Log.w(TAG, "Remote account record downgrades our backup tier ($localBackupTier -> $remoteBackupTier). Confirming with the service before applying it.")
          BackupTierDowngradeCheckJob.enqueue(update.new.proto.backupTier)
        } else {
          PirtchStore.backup.backupTier = remoteBackupTier
        }
      }
    }

    if (update.new.proto.subscriptionManuallyCancelled && !update.old.proto.subscriptionManuallyCancelled) {
      PirtchStore.inAppPayments.updateLocalStateForManualCancellation(InAppPaymentSubscriberRecord.Type.DONATION)
    }

    if (fetchProfile && update.new.proto.avatarUrlPath.isNotBlank()) {
      AppDependencies.jobManager.add(RetrieveProfileAvatarJob(self, update.new.proto.avatarUrlPath))
    }

    if (update.new.proto.username != update.old.proto.username) {
      PirtchStore.account.username = update.new.proto.username
      PirtchStore.account.usernameSyncState = AccountValues.UsernameSyncState.IN_SYNC
      PirtchStore.account.usernameSyncErrorCount = 0

      Log.i(TAG, "Resetting KT data due to username change in storage service.")
      KeyTransparencyApi.reset(aci = PirtchStore.account.requireAci().libSignalAci, field = KeyTransparency.AccountDataField.USERNAME_HASH, keyTransparencyStore = KeyTransparencyStore)
    }

    if (update.new.proto.usernameLink != null) {
      val remoteServerId = UuidUtil.parseOrNull(update.new.proto.usernameLink!!.serverId.toByteArray())

      if (remoteServerId != null) {
        PirtchStore.account.usernameLink = UsernameLinkComponents(
          update.new.proto.usernameLink!!.entropy.toByteArray(),
          remoteServerId
        )

        PirtchStore.misc.usernameQrCodeColorScheme = StorageSyncModels.remoteToLocalUsernameColor(update.new.proto.usernameLink!!.color)
      } else {
        Log.w(TAG, "Remote username link had a malformed serverId. Ignoring the username link.")
      }
    }

    PirtchStore.releaseChannel.releaseChannelRecipientId?.let { releaseChannelId ->
      update.new.proto.releaseNotesChatBlocked?.let { blocked -> PirtchDatabase.recipients.setBlocked(releaseChannelId, blocked, if (blocked) update.new.proto.releaseNotesChatBlockedAt ?: 0 else 0) }
      update.new.proto.releaseNotesChatMutedUntilTimestamp?.let { PirtchDatabase.recipients.setMuted(releaseChannelId, it) }
      if (update.new.proto.releaseNotesChatArchived != null && update.new.proto.releaseNotesChatMarkedUnread != null) {
        PirtchDatabase.threads.applyStorageSyncReleaseChannelUpdate(releaseChannelId, update.new.proto.releaseNotesChatArchived!!, update.new.proto.releaseNotesChatMarkedUnread!!)
      }
      Recipient.live(releaseChannelId).refresh()
    }

    PirtchStore.notificationProfile.syncDisabled = update.new.proto.notificationProfileSyncDisabled
    if (update.new.proto.notificationProfileManualOverride != null) {
      if (update.new.proto.notificationProfileManualOverride!!.enabled != null) {
        Log.i(TAG, "Found a remote enabled notification override")
        val remoteProfile = update.new.proto.notificationProfileManualOverride!!.enabled!!
        val remoteId = UuidUtil.parseOrNull(remoteProfile.id)
        val remoteEndTime = if (remoteProfile.endAtTimestampMs == 0L) Long.MAX_VALUE else remoteProfile.endAtTimestampMs

        if (remoteId == null) {
          Log.w(TAG, "Remote notification profile id is not valid")
        } else {
          val query = SqlUtil.buildQuery("${NotificationProfileTables.NotificationProfileTable.NOTIFICATION_PROFILE_ID} = ?", NotificationProfileId(remoteId))
          val localProfile = PirtchDatabase.notificationProfiles.getProfile(query)

          if (localProfile == null) {
            Log.w(TAG, "Unable to find local notification profile with given remote id $remoteId")
          } else {
            Log.i(TAG, "Setting manually enabled profile to ${localProfile.id} ending at $remoteEndTime.")
            PirtchStore.notificationProfile.manuallyEnabledProfile = localProfile.id
            PirtchStore.notificationProfile.manuallyEnabledUntil = remoteEndTime
            PirtchStore.notificationProfile.manuallyDisabledAt = 0L
          }
        }
      } else if (update.new.proto.notificationProfileManualOverride!!.disabledAtTimestampMs != null) {
        Log.i(TAG, "Found a remote disabled notification override for ${update.new.proto.notificationProfileManualOverride!!.disabledAtTimestampMs!!}")
        PirtchStore.notificationProfile.manuallyEnabledProfile = 0
        PirtchStore.notificationProfile.manuallyEnabledUntil = 0
        PirtchStore.notificationProfile.manuallyDisabledAt = update.new.proto.notificationProfileManualOverride!!.disabledAtTimestampMs!!
      }
    }
  }

  @JvmStatic
  fun scheduleSyncForDataChange() {
    if (!PirtchStore.registration.isRegistrationComplete) {
      Log.d(TAG, "Registration still ongoing. Ignore sync request.")
      return
    }
    AppDependencies.jobManager.add(StorageSyncJob.forLocalChange())
  }

  @JvmStatic
  fun scheduleRoutineSync() {
    val timeSinceLastSync = System.currentTimeMillis() - PirtchStore.storageService.lastSyncTime

    if (timeSinceLastSync > REFRESH_INTERVAL && PirtchStore.registration.isRegistrationComplete) {
      Log.d(TAG, "Scheduling a sync. Last sync was $timeSinceLastSync ms ago.")
      AppDependencies.jobManager.add(StorageSyncJob.forRemoteChange())
    } else {
      Log.d(TAG, "No need for sync. Last sync was $timeSinceLastSync ms ago.")
    }
  }

  private fun isBackupTierDowngrade(from: MessageBackupTier?, to: MessageBackupTier?): Boolean {
    return when (from) {
      null -> false
      MessageBackupTier.FREE -> to == null
      MessageBackupTier.PAID -> to == null || to == MessageBackupTier.FREE
    }
  }

  private fun SettingsValues.UnreadBadgeType.toRemoteBadgeType(): AccountRecord.UnreadBadgeType {
    return when (this) {
      SettingsValues.UnreadBadgeType.UNKNOWN_BADGE_TYPE -> AccountRecord.UnreadBadgeType.UNKNOWN_BADGE_TYPE
      SettingsValues.UnreadBadgeType.UNREAD_MESSAGES -> AccountRecord.UnreadBadgeType.UNREAD_MESSAGES
      SettingsValues.UnreadBadgeType.UNREAD_CHATS -> AccountRecord.UnreadBadgeType.UNREAD_CHATS
    }
  }

  fun getOptionalBool(remote: OptionalBool, local: OptionalBool): OptionalBool {
    return if (remote == OptionalBool.UNSET) {
      local
    } else {
      remote
    }
  }

  fun Boolean?.toOptionalBool(): OptionalBool {
    return when (this) {
      null -> OptionalBool.UNSET
      true -> OptionalBool.ENABLED
      false -> OptionalBool.DISABLED
    }
  }

  fun OptionalBool.toBool(): Boolean? {
    return when (this) {
      OptionalBool.UNSET -> null
      OptionalBool.ENABLED -> true
      OptionalBool.DISABLED -> false
    }
  }

  class IdDifferenceResult(
    @JvmField val remoteOnlyIds: List<StorageId>,
    @JvmField val localOnlyIds: List<StorageId>,
    val hasTypeMismatches: Boolean
  ) {
    val isEmpty: Boolean
      get() = remoteOnlyIds.isEmpty() && localOnlyIds.isEmpty()

    override fun toString(): String {
      return "remoteOnly: ${remoteOnlyIds.size}, localOnly: ${localOnlyIds.size}, hasTypeMismatches: $hasTypeMismatches"
    }
  }

  class WriteOperationResult(
    @JvmField val manifest: PirtchStorageManifest,
    @JvmField val inserts: List<PirtchStorageRecord>,
    @JvmField val deletes: List<ByteArray>
  ) {
    val isEmpty: Boolean
      get() = inserts.isEmpty() && deletes.isEmpty()

    override fun toString(): String {
      return if (isEmpty) {
        "Empty"
      } else {
        "ManifestVersion: ${manifest.version}, Total Keys: ${manifest.storageIds.size}, Inserts: ${inserts.size}, Deletes: ${deletes.size}"
      }
    }
  }
}
