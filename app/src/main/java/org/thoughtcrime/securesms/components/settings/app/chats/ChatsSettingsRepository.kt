package org.thoughtcrime.securesms.components.settings.app.chats

import android.net.Uri
import kotlinx.coroutines.flow.StateFlow
import org.pirtch.core.util.ThrottledDebouncer
import org.pirtch.core.util.concurrent.PirtchExecutors
import org.pirtch.remoteconfig.RemoteConfig
import org.thoughtcrime.securesms.backup.LocalExportProgress
import org.thoughtcrime.securesms.components.settings.app.chats.folders.ChatFoldersRepository
import org.thoughtcrime.securesms.database.PirtchDatabase
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.jobs.LocalBackupJob
import org.thoughtcrime.securesms.jobs.MultiDeviceConfigurationUpdateJob
import org.thoughtcrime.securesms.jobs.MultiDeviceContactUpdateJob
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.thoughtcrime.securesms.keyvalue.protos.LocalBackupCreationProgress
import org.thoughtcrime.securesms.recipients.Recipient
import org.thoughtcrime.securesms.storage.StorageSyncHelper
import org.thoughtcrime.securesms.util.BackupUtil
import org.thoughtcrime.securesms.util.ConversationUtil

object ChatsSettingsRepository {

  private val shortcutRefreshDebouncer by lazy { ThrottledDebouncer(500L) }

  fun isLinkPreviewsEnabled(): Boolean = PirtchStore.settings.isLinkPreviewsEnabled

  fun setLinkPreviewsEnabled(enabled: Boolean) {
    PirtchStore.settings.isLinkPreviewsEnabled = enabled
    syncLinkPreviewsState()
  }

  fun isAutoplayStickersAndGifsEnabled(): Boolean = PirtchStore.settings.isAutoplayStickersAndGifsEnabled

  fun setAutoplayStickersAndGifsEnabled(enabled: Boolean) {
    PirtchStore.settings.isAutoplayStickersAndGifsEnabled = enabled
  }

  fun isPreferSystemContactPhotos(): Boolean = PirtchStore.settings.isPreferSystemContactPhotos

  fun setPreferSystemContactPhotos(enabled: Boolean) {
    shortcutRefreshDebouncer.publish { ConversationUtil.refreshRecipientShortcuts() }
    PirtchStore.settings.isPreferSystemContactPhotos = enabled
    syncPreferSystemContactPhotos()
  }

  fun isKeepMutedChatsArchived(): Boolean = PirtchStore.settings.keepMutedChatsArchived

  fun setKeepMutedChatsArchived(enabled: Boolean) {
    PirtchStore.settings.keepMutedChatsArchived = enabled
    syncKeepMutedChatsArchivedState()
  }

  fun isPreferSystemEmoji(): Boolean = PirtchStore.settings.isPreferSystemEmoji

  fun setPreferSystemEmoji(enabled: Boolean) {
    PirtchStore.settings.isPreferSystemEmoji = enabled
  }

  fun isEnterKeySends(): Boolean = PirtchStore.settings.isEnterKeySends

  fun setEnterKeySends(enabled: Boolean) {
    PirtchStore.settings.isEnterKeySends = enabled
  }

  fun isLocalBackupsEnabled(): Boolean = PirtchStore.settings.isBackupEnabled && BackupUtil.canUserAccessBackupDirectory(AppDependencies.application)

  fun getFolderCount(): Int = ChatFoldersRepository.getFolderCount()

  fun isUserUnregistered(): Boolean = PirtchStore.account.isUnauthorizedReceived || !PirtchStore.account.isRegistered

  fun isClientDeprecated(): Boolean = PirtchStore.misc.isClientDeprecated

  fun isPlaintextExportEnabled(): Boolean = RemoteConfig.localPlaintextExport

  fun observePlaintextExportProgress(): StateFlow<LocalBackupCreationProgress> = LocalExportProgress.plaintextProgress

  fun startPlaintextExport(uri: Uri, includeMedia: Boolean) {
    LocalBackupJob.enqueuePlaintextArchive(uri.toString(), includeMedia)
  }

  fun cancelPlaintextExport() {
    AppDependencies.jobManager.cancelAllInQueue(LocalBackupJob.PLAINTEXT_ARCHIVE_QUEUE)
  }

  private fun syncLinkPreviewsState() {
    PirtchExecutors.BOUNDED.execute {
      val isLinkPreviewsEnabled = PirtchStore.settings.isLinkPreviewsEnabled

      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
      AppDependencies.jobManager.add(
        MultiDeviceConfigurationUpdateJob(
          PirtchStore.settings.isReadReceiptsEnabled,
          PirtchStore.settings.isTypingIndicatorsEnabled,
          PirtchStore.settings.isShowUnidentifiedDeliveryIndicatorsEnabled,
          isLinkPreviewsEnabled
        )
      )
    }
  }

  private fun syncPreferSystemContactPhotos() {
    PirtchExecutors.BOUNDED.execute {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      AppDependencies.jobManager.add(MultiDeviceContactUpdateJob(true))
      StorageSyncHelper.scheduleSyncForDataChange()
    }
  }

  private fun syncKeepMutedChatsArchivedState() {
    PirtchExecutors.BOUNDED.execute {
      PirtchDatabase.recipients.markNeedsSync(Recipient.self().id)
      StorageSyncHelper.scheduleSyncForDataChange()
    }
  }
}
