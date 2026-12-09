/*
 * Copyright 2023 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.backup.v2.processor

import okio.ByteString.Companion.EMPTY
import okio.ByteString.Companion.toByteString
import org.pirtch.appsettings.usernamelinks.UsernameQrCodeColorScheme
import org.pirtch.archive.proto.AccountData
import org.pirtch.archive.proto.ChatStyle
import org.pirtch.archive.proto.Frame
import org.pirtch.archive.stream.BackupFrameEmitter
import org.pirtch.core.models.calls.CallDataMode
import org.pirtch.core.models.database.AttachmentId
import org.pirtch.core.models.media.SentMediaQuality
import org.pirtch.core.models.recipients.RecipientId
import org.pirtch.core.util.UuidUtil
import org.pirtch.core.util.logging.Log
import org.pirtch.core.util.toByteArray
import org.pirtch.storage.keyvalue.PhoneNumberPrivacyValues
import org.pirtch.storage.keyvalue.PhoneNumberPrivacyValues.PhoneNumberDiscoverabilityMode
import org.thoughtcrime.securesms.backup.v2.ExportState
import org.thoughtcrime.securesms.backup.v2.ImportState
import org.thoughtcrime.securesms.backup.v2.MessageBackupTier
import org.thoughtcrime.securesms.backup.v2.database.restoreSelfFromBackup
import org.thoughtcrime.securesms.backup.v2.database.restoreWallpaperAttachment
import org.thoughtcrime.securesms.backup.v2.util.ChatStyleConverter
import org.thoughtcrime.securesms.backup.v2.util.isValid
import org.thoughtcrime.securesms.backup.v2.util.isValidUsername
import org.thoughtcrime.securesms.backup.v2.util.parseChatWallpaper
import org.thoughtcrime.securesms.backup.v2.util.toLocal
import org.thoughtcrime.securesms.backup.v2.util.toLocalAttachment
import org.thoughtcrime.securesms.components.settings.app.subscription.InAppPaymentsRepository
import org.thoughtcrime.securesms.conversation.colors.ChatColors
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.database.model.InAppPaymentSubscriberRecord
import org.thoughtcrime.securesms.database.model.databaseprotos.InAppPaymentData
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.RetrieveProfileAvatarJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.keyvalue.SettingsValues
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.util.Environment
import org.thoughtcrime.securesms.util.ProfileUtil
import org.whispersystems.pirtchservice.api.push.UsernameLinkComponents
import org.whispersystems.pirtchservice.api.storage.IAPSubscriptionId.AppleIAPOriginalTransactionId
import org.whispersystems.pirtchservice.api.storage.IAPSubscriptionId.GooglePlayBillingPurchaseToken
import org.whispersystems.pirtchservice.api.subscriptions.SubscriberId
import java.util.Currency
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Handles importing/exporting [AccountData] frames for an archive.
 */
object AccountDataArchiveProcessor {

  private val TAG = Log.tag(AccountDataArchiveProcessor::class)

  fun export(db: PirtchDatabase, pirtchStore: PirtchStore, exportState: ExportState, emitter: BackupFrameEmitter) {
    val selfId = db.recipientTable.getByAci(pirtchStore.accountValues.aci!!).get()
    val selfRecord = db.recipientTable.getRecordForSync(selfId)!!

    val donationCurrency = pirtchStore.inAppPaymentValues.getRecurringDonationCurrency()
    val donationSubscriber = db.inAppPaymentSubscriberTable.getByCurrencyCode(donationCurrency.currencyCode)

    val chatColors = PirtchStore.chatColors.chatColors
    val chatWallpaper = PirtchStore.wallpaper.currentRawWallpaper

    val backupSubscriberRecord = db.inAppPaymentSubscriberTable.getBackupsSubscriber()

    val screenLockTimeoutSeconds = pirtchStore.settingsValues.screenLockTimeout
    val screenLockTimeoutMinutes = if (screenLockTimeoutSeconds > 0) {
      screenLockTimeoutSeconds.seconds.inWholeMinutes.toInt()
    } else {
      null
    }

    val mobileAutoDownload = PirtchStore.settings.mobileMediaDownloadAllowed
    val wifiAutoDownload = PirtchStore.settings.wifiMediaDownloadAllowed

    val username = selfRecord.username?.takeIf { it.isValidUsername() }

    emitter.emit(
      Frame(
        account = AccountData(
          profileKey = selfRecord.profileKey?.toByteString() ?: EMPTY,
          givenName = selfRecord.pirtchProfileName.givenName,
          familyName = selfRecord.pirtchProfileName.familyName,
          avatarUrlPath = selfRecord.pirtchProfileAvatar ?: "",
          svrPin = PirtchStore.svr.pin ?: "",
          username = username,
          usernameLink = if (username != null && pirtchStore.accountValues.usernameLink != null) {
            AccountData.UsernameLink(
              entropy = pirtchStore.accountValues.usernameLink?.entropy?.toByteString() ?: EMPTY,
              serverId = pirtchStore.accountValues.usernameLink?.serverId?.toByteArray()?.toByteString() ?: EMPTY,
              color = pirtchStore.miscValues.usernameQrCodeColorScheme.toRemoteUsernameColor()
            )
          } else {
            null
          },
          accountSettings = AccountData.AccountSettings(
            storyViewReceiptsEnabled = pirtchStore.storyValues.viewedReceiptsEnabled,
            typingIndicators = PirtchStore.settings.isTypingIndicatorsEnabled,
            readReceipts = PirtchStore.settings.isReadReceiptsEnabled,
            sealedSenderIndicators = PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled,
            allowSealedSenderFromAnyone = PirtchStore.settings.isUniversalUnidentifiedAccess,
            linkPreviews = pirtchStore.settingsValues.isLinkPreviewsEnabled,
            notDiscoverableByPhoneNumber = pirtchStore.phoneNumberPrivacyValues.phoneNumberDiscoverabilityMode == PhoneNumberDiscoverabilityMode.NOT_DISCOVERABLE,
            phoneNumberSharingMode = pirtchStore.phoneNumberPrivacyValues.phoneNumberSharingMode.toRemotePhoneNumberSharingMode(),
            preferContactAvatars = pirtchStore.settingsValues.isPreferSystemContactPhotos,
            universalExpireTimerSeconds = pirtchStore.settingsValues.universalExpireTimer,
            preferredReactionEmoji = pirtchStore.emojiValues.rawReactions,
            storiesDisabled = pirtchStore.storyValues.isFeatureDisabled,
            hasViewedOnboardingStory = pirtchStore.storyValues.userHasViewedOnboardingStory,
            hasSetMyStoriesPrivacy = pirtchStore.storyValues.userHasBeenNotifiedAboutStories,
            keepMutedChatsArchived = pirtchStore.settingsValues.keepMutedChatsArchived,
            displayBadgesOnProfile = pirtchStore.inAppPaymentValues.getDisplayBadgesOnProfile(),
            hasSeenGroupStoryEducationSheet = pirtchStore.storyValues.userHasSeenGroupStoryEducationSheet,
            hasCompletedUsernameOnboarding = pirtchStore.uiHintValues.hasCompletedUsernameOnboarding(),
            customChatColors = db.chatColorsTable.getSavedChatColors().toRemoteChatColors().also { colors -> exportState.customChatColorIds.addAll(colors.map { it.id }) },
            optimizeOnDeviceStorage = pirtchStore.backupValues.optimizeStorage && pirtchStore.backupValues.backupTier == MessageBackupTier.PAID,
            backupTier = pirtchStore.backupValues.backupTier?.toBackupLevel(),
            defaultSentMediaQuality = pirtchStore.settingsValues.sentMediaQuality.toRemoteSentMediaQuality(),
            autoDownloadSettings = AccountData.AutoDownloadSettings(
              images = getRemoteAutoDownloadOption("image", mobileAutoDownload, wifiAutoDownload),
              audio = getRemoteAutoDownloadOption("audio", mobileAutoDownload, wifiAutoDownload),
              video = getRemoteAutoDownloadOption("video", mobileAutoDownload, wifiAutoDownload),
              documents = getRemoteAutoDownloadOption("documents", mobileAutoDownload, wifiAutoDownload)
            ),
            screenLockTimeoutMinutes = screenLockTimeoutMinutes,
            pinReminders = pirtchStore.pinValues.pinRemindersEnabled,
            appTheme = pirtchStore.settingsValues.theme.toRemoteAppTheme(),
            callsUseLessDataSetting = pirtchStore.settingsValues.callDataMode.toRemoteCallsUseLessDataSetting(),
            defaultChatStyle = ChatStyleConverter.constructRemoteChatStyle(
              db = db,
              chatColors = chatColors,
              chatColorId = chatColors?.id?.takeIf { it.isValid(exportState) } ?: ChatColors.Id.NotSet,
              chatWallpaper = chatWallpaper,
              backupMode = exportState.backupMode
            ),
            allowAutomaticKeyVerification = pirtchStore.settingsValues.automaticVerificationEnabled,
            hasSeenAdminDeleteEducationDialog = pirtchStore.uiHintValues.hasSeenAdminDeleteEducationDialog(),
            unreadBadgeType = pirtchStore.settingsValues.unreadBadgeType.toRemoteBadgeType(),
            includeMutedChatsInBadge = pirtchStore.settingsValues.includeMutedInBadgeCount,
            notifyForCallsIfMuted = pirtchStore.settingsValues.allowCallsWhileMuted,
            notifyForMentionsIfMuted = pirtchStore.settingsValues.allowMentionsWhileMuted,
            notifyForRepliesIfMuted = pirtchStore.settingsValues.allowRepliesWhileMuted,
            reactionNotifications = pirtchStore.settingsValues.reactionNotifications,
            showUnreadReminders = pirtchStore.settingsValues.unreadReminderEnabled,
            notifyWhenContactJoins = pirtchStore.settingsValues.isNotifyWhenContactJoinsPirtch
          ),
          donationSubscriberData = donationSubscriber?.toSubscriberData(pirtchStore.inAppPaymentValues.isDonationSubscriptionManuallyCancelled()),
          backupsSubscriberData = backupSubscriberRecord?.toIAPSubscriberData(),
          androidSpecificSettings = AccountData.AndroidSpecificSettings(
            useSystemEmoji = pirtchStore.settingsValues.isPreferSystemEmoji,
            screenshotSecurity = PirtchStore.settings.isScreenSecurityEnabled,
            navigationBarSize = pirtchStore.settingsValues.useCompactNavigationBar.toRemoteNavigationBarSize()
          ).takeUnless { Environment.IS_INSTRUMENTATION && PirtchStore.backup.importedEmptyAndroidSettings },
          bioText = selfRecord.about ?: "",
          bioEmoji = selfRecord.aboutEmoji ?: ""
        )
      )
    )
  }

  fun import(accountData: AccountData, selfId: RecipientId, importState: ImportState) {
    PirtchDatabase.recipients.restoreSelfFromBackup(accountData, selfId)

    PirtchStore.account.setRegistered(true)
    if (accountData.svrPin.isNotBlank()) {
      PirtchStore.svr.setPin(accountData.svrPin)
    }

    val settings = accountData.accountSettings

    if (settings != null) {
      importSettings(settings, importState)
    }

    val androidSpecificSettings = accountData.androidSpecificSettings
    if (androidSpecificSettings != null) {
      PirtchStore.settings.isPreferSystemEmoji = androidSpecificSettings.useSystemEmoji
      PirtchStore.settings.isScreenSecurityEnabled = androidSpecificSettings.screenshotSecurity
      PirtchStore.settings.useCompactNavigationBar = androidSpecificSettings.navigationBarSize.toLocalNavigationBarSize()
    } else if (Environment.IS_INSTRUMENTATION) {
      PirtchStore.backup.importedEmptyAndroidSettings = true
    }

    if (accountData.bioText.isNotBlank() || accountData.bioEmoji.isNotBlank()) {
      PirtchDatabase.recipients.setAbout(selfId, accountData.bioText.takeIf { it.isNotBlank() }, accountData.bioEmoji.takeIf { it.isNotBlank() })
    }

    val donationSubscriberData = accountData.donationSubscriberData
    if (donationSubscriberData != null) {
      if (donationSubscriberData.subscriberId.size > 0) {
        val remoteSubscriberId = SubscriberId.fromBytes(donationSubscriberData.subscriberId.toByteArray())
        val localSubscriber = InAppPaymentsRepository.getSubscriber(InAppPaymentSubscriberRecord.Type.DONATION)

        val subscriber = InAppPaymentSubscriberRecord(
          subscriberId = remoteSubscriberId,
          currency = Currency.getInstance(donationSubscriberData.currencyCode),
          type = InAppPaymentSubscriberRecord.Type.DONATION,
          requiresCancel = localSubscriber?.requiresCancel ?: donationSubscriberData.manuallyCancelled,
          paymentMethodType = InAppPaymentsRepository.getLatestPaymentMethodType(InAppPaymentSubscriberRecord.Type.DONATION),
          iapSubscriptionId = null
        )

        InAppPaymentsRepository.setSubscriber(subscriber)
      }

      if (donationSubscriberData.manuallyCancelled) {
        PirtchStore.inAppPayments.updateLocalStateForManualCancellation(InAppPaymentSubscriberRecord.Type.DONATION)
      }
    }

    val backupsSubscriberData = accountData.backupsSubscriberData
    if (backupsSubscriberData != null && backupsSubscriberData.subscriberId.size > 0 && (backupsSubscriberData.purchaseToken != null || backupsSubscriberData.originalTransactionId != null)) {
      val remoteSubscriberId = SubscriberId.fromBytes(backupsSubscriberData.subscriberId.toByteArray())
      val localSubscriber = InAppPaymentsRepository.getSubscriber(InAppPaymentSubscriberRecord.Type.BACKUP)

      val purchaseToken = backupsSubscriberData.purchaseToken
      val subscriber = InAppPaymentSubscriberRecord(
        subscriberId = remoteSubscriberId,
        currency = localSubscriber?.currency,
        type = InAppPaymentSubscriberRecord.Type.BACKUP,
        requiresCancel = localSubscriber?.requiresCancel ?: false,
        paymentMethodType = InAppPaymentData.PaymentMethodType.UNKNOWN,
        iapSubscriptionId = if (purchaseToken != null) {
          GooglePlayBillingPurchaseToken(purchaseToken)
        } else {
          AppleIAPOriginalTransactionId(backupsSubscriberData.originalTransactionId!!)
        }
      )

      InAppPaymentsRepository.setSubscriber(subscriber)
    }

    if (accountData.avatarUrlPath.isNotEmpty()) {
      AppDependencies.jobManager.add(RetrieveProfileAvatarJob.forBackupRestore(Recipient.self().fresh(), accountData.avatarUrlPath))
    }

    val usernameLink = accountData.usernameLink
    if (usernameLink != null) {
      PirtchStore.account.usernameLink = UsernameLinkComponents(
        usernameLink.entropy.toByteArray(),
        UuidUtil.parseOrThrow(usernameLink.serverId.toByteArray())
      )
      PirtchStore.misc.usernameQrCodeColorScheme = usernameLink.color.toLocalUsernameColor()
    } else {
      PirtchStore.account.usernameLink = null
    }

    PirtchDatabase.recipients.clearSelfKeyTransparencyData()

    ProfileUtil.handleSelfProfileKeyChange()

    Recipient.self().live().refresh()
  }

  private fun importSettings(settings: AccountData.AccountSettings, importState: ImportState) {
    PirtchStore.settings.isReadReceiptsEnabled = settings.readReceipts
    PirtchStore.settings.isTypingIndicatorsEnabled = settings.typingIndicators
    PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled = settings.sealedSenderIndicators
    PirtchStore.settings.isUniversalUnidentifiedAccess = settings.allowSealedSenderFromAnyone
    PirtchStore.settings.isLinkPreviewsEnabled = settings.linkPreviews
    PirtchStore.phoneNumberPrivacy.phoneNumberDiscoverabilityMode = if (settings.notDiscoverableByPhoneNumber) PhoneNumberDiscoverabilityMode.NOT_DISCOVERABLE else PhoneNumberDiscoverabilityMode.DISCOVERABLE
    PirtchStore.phoneNumberPrivacy.phoneNumberSharingMode = settings.phoneNumberSharingMode.toLocalPhoneNumberMode()
    PirtchStore.settings.isPreferSystemContactPhotos = settings.preferContactAvatars
    PirtchStore.settings.universalExpireTimer = settings.universalExpireTimerSeconds
    PirtchStore.emoji.rawReactions = settings.preferredReactionEmoji
    PirtchStore.inAppPayments.setDisplayBadgesOnProfile(settings.displayBadgesOnProfile)
    PirtchStore.settings.keepMutedChatsArchived = settings.keepMutedChatsArchived
    PirtchStore.story.userHasBeenNotifiedAboutStories = settings.hasSetMyStoriesPrivacy
    PirtchStore.story.userHasViewedOnboardingStory = settings.hasViewedOnboardingStory
    PirtchStore.story.isFeatureDisabled = settings.storiesDisabled
    PirtchStore.story.userHasSeenGroupStoryEducationSheet = settings.hasSeenGroupStoryEducationSheet
    PirtchStore.story.viewedReceiptsEnabled = settings.storyViewReceiptsEnabled ?: settings.readReceipts
    PirtchStore.backup.optimizeStorage = !importState.backupMode.isLinkAndSync && settings.optimizeOnDeviceStorage
    PirtchStore.backup.backupTier = MessageBackupTier.fromBackupLevel(settings.backupTier)
    PirtchStore.settings.sentMediaQuality = settings.defaultSentMediaQuality.toLocalSentMediaQuality()
    PirtchStore.settings.theme = settings.appTheme.toLocalTheme()
    PirtchStore.settings.callDataMode = settings.callsUseLessDataSetting.toLocalCallDataMode()
    PirtchStore.settings.automaticVerificationEnabled = settings.allowAutomaticKeyVerification
    PirtchStore.settings.setUnreadBadgeType(settings.unreadBadgeType.value)
    PirtchStore.settings.setIncludeMutedInBadgeCount(settings.includeMutedChatsInBadge ?: false)
    PirtchStore.settings.allowCallsWhileMuted = settings.notifyForCallsIfMuted ?: false
    PirtchStore.settings.allowMentionsWhileMuted = settings.notifyForMentionsIfMuted ?: true
    PirtchStore.settings.allowRepliesWhileMuted = settings.notifyForRepliesIfMuted ?: true
    PirtchStore.settings.reactionNotifications = settings.reactionNotifications ?: true
    PirtchStore.settings.unreadReminderEnabled = settings.showUnreadReminders ?: true
    PirtchStore.settings.isNotifyWhenContactJoinsPirtch = settings.notifyWhenContactJoins ?: false

    val autoDownloadSettings = settings.autoDownloadSettings
    if (autoDownloadSettings != null) {
      val mobileAndWifiDownloadSet = autoDownloadSettings.toLocalAutoDownloadSet(AccountData.AutoDownloadSettings.AutoDownloadOption.WIFI_AND_CELLULAR)
      val wifiDownloadSet = mobileAndWifiDownloadSet + autoDownloadSettings.toLocalAutoDownloadSet(AccountData.AutoDownloadSettings.AutoDownloadOption.WIFI)

      PirtchStore.settings.mobileMediaDownloadAllowed = mobileAndWifiDownloadSet
      PirtchStore.settings.wifiMediaDownloadAllowed = wifiDownloadSet
    }

    val screenLockTimeoutMinutes = settings.screenLockTimeoutMinutes
    if (screenLockTimeoutMinutes != null) {
      PirtchStore.settings.screenLockTimeout = screenLockTimeoutMinutes.minutes.inWholeSeconds
    }

    val pinReminders = settings.pinReminders
    if (pinReminders != null) {
      PirtchStore.pin.pinRemindersEnabled = pinReminders
    }

    settings.customChatColors
      .mapNotNull { chatColor ->
        val id = ChatColors.Id.forLongValue(chatColor.id)
        val solidColor = chatColor.solid
        val gradientColor = chatColor.gradient
        when {
          solidColor != null -> {
            ChatColors.forColor(id, solidColor)
          }
          gradientColor != null -> {
            ChatColors.forGradient(
              id,
              ChatColors.LinearGradient(
                degrees = gradientColor.angle.toFloat(),
                colors = gradientColor.colors.toIntArray(),
                positions = gradientColor.positions.toFloatArray()
              )
            )
          }
          else -> null
        }
      }
      .forEach { chatColor ->
        // We need to use the "NotSet" chatId so that this operation is treated as an insert rather than an update
        val saved = PirtchDatabase.chatColors.saveChatColors(chatColor.withId(ChatColors.Id.NotSet))
        importState.remoteToLocalColorId[chatColor.id.longValue] = saved.id.longValue
      }

    val defaultChatStyle = settings.defaultChatStyle
    if (defaultChatStyle != null) {
      val chatColors = defaultChatStyle.toLocal(importState)
      PirtchStore.chatColors.chatColors = chatColors

      val wallpaperAttachmentId: AttachmentId? = defaultChatStyle.wallpaperPhoto?.let { filePointer ->
        filePointer.toLocalAttachment()?.let {
          PirtchDatabase.attachments.restoreWallpaperAttachment(it)
        }
      }

      PirtchStore.wallpaper.wallpaper = defaultChatStyle.parseChatWallpaper(wallpaperAttachmentId)
    } else {
      PirtchStore.chatColors.chatColors = null
      PirtchStore.wallpaper.wallpaper = null
    }

    if (settings.preferredReactionEmoji.isNotEmpty()) {
      PirtchStore.emoji.rawReactions = settings.preferredReactionEmoji
    }

    if (settings.hasCompletedUsernameOnboarding) {
      PirtchStore.uiHints.setHasCompletedUsernameOnboarding(true)
    }

    if (settings.hasSeenAdminDeleteEducationDialog) {
      PirtchStore.uiHints.setHasSeenAdminDeleteEducationDialog()
    }
  }

  private fun PhoneNumberPrivacyValues.PhoneNumberSharingMode.toRemotePhoneNumberSharingMode(): AccountData.PhoneNumberSharingMode {
    return when (this) {
      PhoneNumberPrivacyValues.PhoneNumberSharingMode.DEFAULT -> AccountData.PhoneNumberSharingMode.EVERYBODY
      PhoneNumberPrivacyValues.PhoneNumberSharingMode.EVERYBODY -> AccountData.PhoneNumberSharingMode.EVERYBODY
      PhoneNumberPrivacyValues.PhoneNumberSharingMode.NOBODY -> AccountData.PhoneNumberSharingMode.NOBODY
    }
  }

  private fun AccountData.PhoneNumberSharingMode.toLocalPhoneNumberMode(): PhoneNumberPrivacyValues.PhoneNumberSharingMode {
    return when (this) {
      AccountData.PhoneNumberSharingMode.UNKNOWN -> PhoneNumberPrivacyValues.PhoneNumberSharingMode.EVERYBODY
      AccountData.PhoneNumberSharingMode.EVERYBODY -> PhoneNumberPrivacyValues.PhoneNumberSharingMode.EVERYBODY
      AccountData.PhoneNumberSharingMode.NOBODY -> PhoneNumberPrivacyValues.PhoneNumberSharingMode.NOBODY
    }
  }

  private fun AccountData.UsernameLink.Color?.toLocalUsernameColor(): UsernameQrCodeColorScheme {
    return when (this) {
      AccountData.UsernameLink.Color.BLUE -> UsernameQrCodeColorScheme.Blue
      AccountData.UsernameLink.Color.WHITE -> UsernameQrCodeColorScheme.White
      AccountData.UsernameLink.Color.GREY -> UsernameQrCodeColorScheme.Grey
      AccountData.UsernameLink.Color.OLIVE -> UsernameQrCodeColorScheme.Tan
      AccountData.UsernameLink.Color.GREEN -> UsernameQrCodeColorScheme.Green
      AccountData.UsernameLink.Color.ORANGE -> UsernameQrCodeColorScheme.Orange
      AccountData.UsernameLink.Color.PINK -> UsernameQrCodeColorScheme.Pink
      AccountData.UsernameLink.Color.PURPLE -> UsernameQrCodeColorScheme.Purple
      else -> UsernameQrCodeColorScheme.Blue
    }
  }

  private fun UsernameQrCodeColorScheme.toRemoteUsernameColor(): AccountData.UsernameLink.Color {
    return when (this) {
      UsernameQrCodeColorScheme.Blue -> AccountData.UsernameLink.Color.BLUE
      UsernameQrCodeColorScheme.White -> AccountData.UsernameLink.Color.WHITE
      UsernameQrCodeColorScheme.Grey -> AccountData.UsernameLink.Color.GREY
      UsernameQrCodeColorScheme.Tan -> AccountData.UsernameLink.Color.OLIVE
      UsernameQrCodeColorScheme.Green -> AccountData.UsernameLink.Color.GREEN
      UsernameQrCodeColorScheme.Orange -> AccountData.UsernameLink.Color.ORANGE
      UsernameQrCodeColorScheme.Pink -> AccountData.UsernameLink.Color.PINK
      UsernameQrCodeColorScheme.Purple -> AccountData.UsernameLink.Color.PURPLE
    }
  }

  /**
   * This method only supports donations subscriber data, and assumes there is a currency code available.
   */
  private fun InAppPaymentSubscriberRecord.toSubscriberData(manuallyCancelled: Boolean): AccountData.SubscriberData {
    val subscriberId = subscriberId.bytes.toByteString()
    val currencyCode = currency!!.currencyCode
    return AccountData.SubscriberData(subscriberId = subscriberId, currencyCode = currencyCode, manuallyCancelled = manuallyCancelled)
  }

  private fun InAppPaymentSubscriberRecord?.toIAPSubscriberData(): AccountData.IAPSubscriberData? {
    if (this == null) {
      return null
    }

    val builder = AccountData.IAPSubscriberData.Builder()
      .subscriberId(this.subscriberId.bytes.toByteString())

    if (this.iapSubscriptionId?.purchaseToken != null) {
      builder.purchaseToken(this.iapSubscriptionId.purchaseToken)
    } else if (this.iapSubscriptionId?.originalTransactionId != null) {
      builder.originalTransactionId(this.iapSubscriptionId.originalTransactionId)
    }

    return builder.build()
  }

  private fun List<ChatColors>.toRemoteChatColors(): List<ChatStyle.CustomChatColor> {
    return this
      .mapNotNull { local ->
        if (local.linearGradient != null) {
          ChatStyle.CustomChatColor(
            id = local.id.longValue,
            gradient = ChatStyle.Gradient(
              angle = local.linearGradient.degrees.toInt(),
              colors = local.linearGradient.colors.toList(),
              positions = local.linearGradient.positions.toList()
            )
          )
        } else if (local.singleColor != null) {
          ChatStyle.CustomChatColor(
            id = local.id.longValue,
            solid = local.singleColor
          )
        } else {
          Log.w(TAG, "Invalid custom color (id = ${local.id}, no gradient or solid color!")
          null
        }
      }
  }

  private fun SentMediaQuality.toRemoteSentMediaQuality(): AccountData.SentMediaQuality {
    return when (this) {
      SentMediaQuality.STANDARD -> AccountData.SentMediaQuality.STANDARD
      SentMediaQuality.HIGH -> AccountData.SentMediaQuality.HIGH
    }
  }

  private fun AccountData.SentMediaQuality?.toLocalSentMediaQuality(): SentMediaQuality {
    return when (this) {
      AccountData.SentMediaQuality.HIGH -> SentMediaQuality.HIGH
      AccountData.SentMediaQuality.STANDARD -> SentMediaQuality.STANDARD
      AccountData.SentMediaQuality.UNKNOWN_QUALITY -> SentMediaQuality.STANDARD
      null -> SentMediaQuality.STANDARD
    }
  }

  private fun getRemoteAutoDownloadOption(mediaType: String, mobileSet: Set<String>, wifiSet: Set<String>): AccountData.AutoDownloadSettings.AutoDownloadOption {
    return when {
      mobileSet.contains(mediaType) -> AccountData.AutoDownloadSettings.AutoDownloadOption.WIFI_AND_CELLULAR
      wifiSet.contains(mediaType) -> AccountData.AutoDownloadSettings.AutoDownloadOption.WIFI
      else -> AccountData.AutoDownloadSettings.AutoDownloadOption.NEVER
    }
  }

  private fun AccountData.AutoDownloadSettings.toLocalAutoDownloadSet(option: AccountData.AutoDownloadSettings.AutoDownloadOption): Set<String> {
    val out = mutableSetOf<String>()
    if (this.images == option) {
      out += "image"
    }
    if (this.audio == option) {
      out += "audio"
    }
    if (this.video == option) {
      out += "video"
    }
    if (this.documents == option) {
      out += "documents"
    }
    return out
  }

  private fun Boolean.toRemoteNavigationBarSize(): AccountData.AndroidSpecificSettings.NavigationBarSize {
    return if (this) {
      AccountData.AndroidSpecificSettings.NavigationBarSize.COMPACT
    } else {
      AccountData.AndroidSpecificSettings.NavigationBarSize.NORMAL
    }
  }

  private fun AccountData.AndroidSpecificSettings.NavigationBarSize.toLocalNavigationBarSize(): Boolean {
    return when (this) {
      AccountData.AndroidSpecificSettings.NavigationBarSize.COMPACT -> true
      AccountData.AndroidSpecificSettings.NavigationBarSize.NORMAL -> false
      AccountData.AndroidSpecificSettings.NavigationBarSize.UNKNOWN_BAR_SIZE -> false
    }
  }

  private fun SettingsValues.Theme.toRemoteAppTheme(): AccountData.AppTheme {
    return when (this) {
      SettingsValues.Theme.SYSTEM -> AccountData.AppTheme.SYSTEM
      SettingsValues.Theme.LIGHT -> AccountData.AppTheme.LIGHT
      SettingsValues.Theme.DARK -> AccountData.AppTheme.DARK
    }
  }

  private fun AccountData.AppTheme.toLocalTheme(): SettingsValues.Theme {
    return when (this) {
      AccountData.AppTheme.SYSTEM -> SettingsValues.Theme.SYSTEM
      AccountData.AppTheme.LIGHT -> SettingsValues.Theme.LIGHT
      AccountData.AppTheme.DARK -> SettingsValues.Theme.DARK
      AccountData.AppTheme.UNKNOWN_APP_THEME -> SettingsValues.Theme.SYSTEM
    }
  }

  private fun CallDataMode.toRemoteCallsUseLessDataSetting(): AccountData.CallsUseLessDataSetting {
    return when (this) {
      CallDataMode.LOW_ALWAYS -> AccountData.CallsUseLessDataSetting.WIFI_AND_MOBILE_DATA
      CallDataMode.HIGH_ON_WIFI -> AccountData.CallsUseLessDataSetting.MOBILE_DATA_ONLY
      CallDataMode.HIGH_ALWAYS -> AccountData.CallsUseLessDataSetting.NEVER
    }
  }

  private fun AccountData.CallsUseLessDataSetting.toLocalCallDataMode(): CallDataMode {
    return when (this) {
      AccountData.CallsUseLessDataSetting.WIFI_AND_MOBILE_DATA -> CallDataMode.LOW_ALWAYS
      AccountData.CallsUseLessDataSetting.MOBILE_DATA_ONLY -> CallDataMode.HIGH_ON_WIFI
      AccountData.CallsUseLessDataSetting.NEVER -> CallDataMode.HIGH_ALWAYS
      AccountData.CallsUseLessDataSetting.UNKNOWN_CALL_DATA_SETTING -> CallDataMode.HIGH_ALWAYS
    }
  }

  private fun SettingsValues.UnreadBadgeType.toRemoteBadgeType(): AccountData.AccountSettings.UnreadBadgeType {
    return when (this) {
      SettingsValues.UnreadBadgeType.UNREAD_MESSAGES -> AccountData.AccountSettings.UnreadBadgeType.UNREAD_MESSAGES
      SettingsValues.UnreadBadgeType.UNREAD_CHATS -> AccountData.AccountSettings.UnreadBadgeType.UNREAD_CHATS
      SettingsValues.UnreadBadgeType.UNKNOWN_BADGE_TYPE -> AccountData.AccountSettings.UnreadBadgeType.UNREAD_MESSAGES
    }
  }
}
