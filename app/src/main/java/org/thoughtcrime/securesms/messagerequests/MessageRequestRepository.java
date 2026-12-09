package org.thoughtcrime.securesms.messagerequests;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.WorkerThread;

import org.pirtch.core.models.recipients.RecipientId;
import org.pirtch.core.util.Result;
import org.pirtch.core.util.concurrent.PirtchExecutors;
import org.pirtch.core.util.groups.GroupChangeException;
import org.pirtch.core.util.logging.Log;
import org.pirtch.storageservice.storage.protos.groups.local.DecryptedGroup;
import org.thoughtcrime.securesms.database.GroupTable;
import org.thoughtcrime.securesms.database.MessageTable;
import org.thoughtcrime.securesms.database.RecipientTable;
import org.thoughtcrime.securesms.database.PirtchDatabase;
import org.thoughtcrime.securesms.database.ThreadTable;
import org.thoughtcrime.securesms.database.model.GroupRecord;
import org.thoughtcrime.securesms.dependencies.AppDependencies;
import org.thoughtcrime.securesms.groups.GroupId;
import org.thoughtcrime.securesms.groups.GroupManager;
import org.thoughtcrime.securesms.groups.ui.GroupChangeErrorCallback;
import org.thoughtcrime.securesms.groups.ui.GroupChangeFailureReason;
import org.thoughtcrime.securesms.jobs.GroupV2UpdateSelfProfileKeyJob;
import org.thoughtcrime.securesms.jobs.MultiDeviceMessageRequestResponseJob;
import org.thoughtcrime.securesms.jobs.ReportSpamJob;
import org.thoughtcrime.securesms.jobs.SendViewedReceiptJob;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.mms.MmsException;
import org.thoughtcrime.securesms.mms.OutgoingMessage;
import org.thoughtcrime.securesms.notifications.MarkReadReceiver;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.thoughtcrime.securesms.recipients.RecipientUtil;
import org.thoughtcrime.securesms.sms.MessageSender;
import org.whispersystems.pirtchservice.internal.push.exceptions.GroupPatchNotAcceptedException;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import io.reactivex.rxjava3.core.Completable;
import io.reactivex.rxjava3.core.Single;
import io.reactivex.rxjava3.schedulers.Schedulers;
import kotlin.Unit;

public final class MessageRequestRepository {

  private static final String TAG                  = Log.tag(MessageRequestRepository.class);
  private static final int    MIN_GROUPS_THRESHOLD = 2;
  private static final int    MAX_MEMBER_NAMES     = 4;

  private final Context  context;
  private final Executor executor;

  public MessageRequestRepository(@NonNull Context context) {
    this.context  = context.getApplicationContext();
    this.executor = PirtchExecutors.BOUNDED;
  }

  @WorkerThread
  public @NonNull MessageRequestRecipientInfo getRecipientInfo(@NonNull RecipientId recipientId, long threadId) {
    List<String>          sharedGroups = PirtchDatabase.groups().getPushGroupNamesContainingMember(recipientId);
    Optional<GroupRecord> groupRecord  = PirtchDatabase.groups().getGroup(recipientId);
    GroupInfo             groupInfo    = GroupInfo.ZERO;

    if (groupRecord.isPresent()) {
      List<RecipientId> memberIds      = groupRecord.get().getMembers();
      RecipientId       selfId         = Recipient.self().getId();
      List<Recipient>   membersPreview = memberIds.stream().filter(id -> !id.equals(selfId)).limit(MAX_MEMBER_NAMES).map(Recipient::resolved).collect(Collectors.toList());

      if (groupRecord.get().getHasV2GroupProperties()) {
        boolean         groupHasExistingContacts = PirtchDatabase.recipients().hasAnyProfileSharingOrSystemContact(memberIds);
        DecryptedGroup  decryptedGroup           = groupRecord.get().requireV2GroupProperties().getDecryptedGroup();
        boolean         nameVerified             = groupRecord.get().getVerifiedNameHash() != null && Arrays.equals(GroupTable.computeVerifiedNameHash(groupRecord.get().getTitle()), groupRecord.get().getVerifiedNameHash());

        groupInfo = new GroupInfo(decryptedGroup.members.size(), decryptedGroup.pendingMembers.size(), decryptedGroup.description, groupHasExistingContacts, membersPreview, groupRecord.get().isMember(), groupRecord.get().isTerminated(), nameVerified, groupRecord.get().isDeletedDataTombstone());
      } else {
        groupInfo = new GroupInfo(memberIds.size(), 0, "", false, membersPreview, groupRecord.get().isActive(), false, false, false);
      }
    }

    Recipient recipient = Recipient.resolved(recipientId);

    if (sharedGroups.isEmpty() && recipient.getHasGroupsInCommon()) {
      PirtchDatabase.recipients().clearHasGroupsInCommon(recipient.getId());
    }

    return new MessageRequestRecipientInfo(
        recipient,
        groupInfo,
        sharedGroups,
        getMessageRequestState(recipient, threadId)
    );
  }

  @WorkerThread
  public @NonNull MessageRequestState getMessageRequestState(@NonNull Recipient recipient, long threadId) {
    if (recipient.isBlocked()) {
      boolean reportedAsSpam = reportedAsSpam(threadId);
      if (recipient.isGroup()) {
        return new MessageRequestState(MessageRequestState.State.BLOCKED_GROUP, reportedAsSpam);
      } else {
        return new MessageRequestState(MessageRequestState.State.INDIVIDUAL_BLOCKED, reportedAsSpam);
      }
    } else if (threadId <= 0) {
      return MessageRequestState.NONE;
    } else if (recipient.isPushV2Group()) {
      switch (getGroupMemberLevel(recipient.getId())) {
        case NOT_A_MEMBER:
          return MessageRequestState.NONE;
        case PENDING_MEMBER: {
          boolean reportedAsSpam = reportedAsSpam(threadId);
          return new MessageRequestState(MessageRequestState.State.GROUP_V2_INVITE, reportedAsSpam);
        }
        default: {
          if (RecipientUtil.isMessageRequestAccepted(threadId)) {
            return MessageRequestState.NONE;
          } else {
            boolean reportedAsSpam = reportedAsSpam(threadId);
            return new MessageRequestState(MessageRequestState.State.GROUP_V2_ADD, reportedAsSpam);
          }
        }
      }
    } else if (!RecipientUtil.isLegacyProfileSharingAccepted(recipient) && isLegacyThread(recipient)) {
      if (recipient.isGroup()) {
        return MessageRequestState.DEPRECATED_V1;
      } else {
        return new MessageRequestState(MessageRequestState.State.LEGACY_INDIVIDUAL);
      }
    } else if (recipient.isPushV1Group()) {
      if (RecipientUtil.isMessageRequestAccepted(threadId)) {
        return MessageRequestState.DEPRECATED_V1;
      } else if (!recipient.isActiveGroup()) {
        return MessageRequestState.NONE;
      } else {
        return MessageRequestState.DEPRECATED_V1;
      }
    } else {
      if (RecipientUtil.isMessageRequestAccepted(threadId)) {
        return MessageRequestState.NONE;
      } else {
        Recipient.HiddenState hiddenState    = RecipientUtil.getRecipientHiddenState(threadId);
        boolean               reportedAsSpam = reportedAsSpam(threadId);

        if (hiddenState == Recipient.HiddenState.NOT_HIDDEN) {
          return new MessageRequestState(MessageRequestState.State.INDIVIDUAL, reportedAsSpam);
        } else if (hiddenState == Recipient.HiddenState.HIDDEN) {
          return new MessageRequestState(MessageRequestState.State.NONE_HIDDEN, reportedAsSpam);
        } else {
          return new MessageRequestState(MessageRequestState.State.INDIVIDUAL_HIDDEN, reportedAsSpam);
        }
      }
    }
  }

  public boolean threadContainsSms(long threadId) {
    return PirtchDatabase.messages().threadContainsSms(threadId);
  }

  private boolean reportedAsSpam(long threadId) {
    return PirtchDatabase.messages().hasReportSpamMessage(threadId) ||
           PirtchDatabase.messages().getOutgoingSecureMessageCount(threadId) > 0;
  }

  @SuppressWarnings("unchecked")
  public @NonNull Single<Result<Unit, GroupChangeFailureReason>> acceptMessageRequest(@NonNull RecipientId recipientId, long threadId) {
    //noinspection CodeBlock2Expr
    return Single.<Result<Unit, GroupChangeFailureReason>>create(emitter -> {
      acceptMessageRequest(
          recipientId,
          threadId,
          () -> emitter.onSuccess(Result.success(Unit.INSTANCE)),
          reason -> emitter.onSuccess(Result.failure(reason))
      );
    }).subscribeOn(Schedulers.io());
  }

  public void acceptMessageRequest(@NonNull RecipientId recipientId,
                                   long threadId,
                                   @NonNull Runnable onMessageRequestAccepted,
                                   @NonNull GroupChangeErrorCallback error)
  {
    executor.execute(() -> {
      Recipient recipient = Recipient.resolved(recipientId);
      if (recipient.isPushV2Group()) {
        try {
          GroupId.V2 groupId = recipient.requireGroupId().requireV2();

          Log.i(TAG, "GV2 accepting invite");
          GroupManager.acceptInvite(context, groupId);

          RecipientTable recipientTable = PirtchDatabase.recipients();
          recipientTable.setProfileSharing(recipientId, true);

          Log.i(TAG, "Ensuring our profile key is up to date in the accepted group");
          AppDependencies.getJobManager().add(GroupV2UpdateSelfProfileKeyJob.withoutLimits(groupId));

          insertMessageRequestAccept(recipient, threadId);
          onMessageRequestAccepted.run();
        } catch (GroupChangeException | IOException e) {
          Log.w(TAG, e);
          error.onError(GroupChangeFailureReason.fromException(e));
        }
      } else {
        RecipientTable recipientTable = PirtchDatabase.recipients();
        recipientTable.setProfileSharing(recipientId, true);

        MessageSender.sendProfileKey(threadId);

        List<MessageTable.MarkedMessageInfo> messageIds = PirtchDatabase.threads().setEntireThreadRead(threadId);
        AppDependencies.getMessageNotifier().updateNotification(context);
        MarkReadReceiver.process(messageIds);

        List<MessageTable.MarkedMessageInfo> viewedInfos = PirtchDatabase.messages().getViewedIncomingMessages(threadId);

        SendViewedReceiptJob.enqueue(threadId, recipientId, viewedInfos);

        if (PirtchStore.account().isMultiDevice()) {
          AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forAccept(recipientId));
        }

        insertMessageRequestAccept(recipient, threadId);
        onMessageRequestAccepted.run();
      }
    });
  }

  private void insertMessageRequestAccept(Recipient recipient, long threadId) {
    try {
      PirtchDatabase.messages().insertMessageOutbox(
          OutgoingMessage.messageRequestAcceptMessage(recipient, System.currentTimeMillis(), TimeUnit.SECONDS.toMillis(recipient.getExpiresInSeconds())),
          threadId,
          false,
          null
      );
    } catch (MmsException e) {
      Log.w(TAG, "Unable to insert message request accept message", e);
    }
  }

  @SuppressWarnings("unchecked")
  public @NonNull Single<Result<Unit, GroupChangeFailureReason>> deleteMessageRequest(@NonNull RecipientId recipientId, long threadId) {
    //noinspection CodeBlock2Expr
    return Single.<Result<Unit, GroupChangeFailureReason>>create(emitter -> {
      deleteMessageRequest(
          recipientId,
          threadId,
          () -> emitter.onSuccess(Result.success(Unit.INSTANCE)),
          reason -> emitter.onSuccess(Result.failure(reason))
      );
    }).subscribeOn(Schedulers.io());
  }

  public void deleteMessageRequest(@NonNull RecipientId recipientId,
                                   long threadId,
                                   @NonNull Runnable onMessageRequestDeleted,
                                   @NonNull GroupChangeErrorCallback error)
  {
    executor.execute(() -> {
      Recipient resolved = Recipient.resolved(recipientId);

      if (resolved.isGroup() && resolved.requireGroupId().isPush()) {
        try {
          GroupManager.leaveGroupFromBlockOrMessageRequest(context, resolved.requireGroupId().requirePush());
        } catch (GroupChangeException | GroupPatchNotAcceptedException e) {
          if (PirtchDatabase.groups().isCurrentMember(resolved.requireGroupId().requirePush(), Recipient.self().getId())) {
            Log.w(TAG, "Failed to leave group, and we're still a member.", e);
            error.onError(GroupChangeFailureReason.fromException(e));
            return;
          } else {
            Log.w(TAG, "Failed to leave group, but we're not a member, so ignoring.");
          }
        } catch (IOException e) {
          Log.w(TAG, e);
          error.onError(GroupChangeFailureReason.fromException(e));
          return;
        }
      }

      if (PirtchStore.account().isMultiDevice()) {
        AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forDelete(recipientId));
      }

      ThreadTable threadTable = PirtchDatabase.threads();
      threadTable.deleteConversation(threadId);

      onMessageRequestDeleted.run();
    });
  }

  @SuppressWarnings("unchecked")
  public @NonNull Single<Result<Unit, GroupChangeFailureReason>> blockMessageRequest(@NonNull RecipientId recipientId) {
    //noinspection CodeBlock2Expr
    return Single.<Result<Unit, GroupChangeFailureReason>>create(emitter -> {
      blockMessageRequest(
          recipientId,
          () -> emitter.onSuccess(Result.success(Unit.INSTANCE)),
          reason -> emitter.onSuccess(Result.failure(reason))
      );
    }).subscribeOn(Schedulers.io());
  }

  public void blockMessageRequest(@NonNull RecipientId recipientId,
                                  @NonNull Runnable onMessageRequestBlocked,
                                  @NonNull GroupChangeErrorCallback error)
  {
    executor.execute(() -> {
      Recipient recipient = Recipient.resolved(recipientId);
      try {
        RecipientUtil.block(context, recipient);
      } catch (GroupChangeException | IOException e) {
        Log.w(TAG, e);
        error.onError(GroupChangeFailureReason.fromException(e));
        return;
      }
      Recipient.live(recipientId).refresh();

      if (PirtchStore.account().isMultiDevice()) {
        AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forBlock(recipientId));
      }

      onMessageRequestBlocked.run();
    });
  }

  @SuppressWarnings("unchecked")
  public @NonNull Completable reportSpamMessageRequest(@NonNull RecipientId recipientId, long threadId) {
    //noinspection CodeBlock2Expr
    return Completable.create(emitter -> {
      reportSpamMessageRequest(
          recipientId,
          threadId,
          emitter::onComplete
      );
    }).subscribeOn(Schedulers.io());
  }

  @SuppressWarnings("unchecked")
  public @NonNull Single<Result<Unit, GroupChangeFailureReason>> blockAndReportSpamMessageRequest(@NonNull RecipientId recipientId, long threadId) {
    //noinspection CodeBlock2Expr
    return Single.<Result<Unit, GroupChangeFailureReason>>create(emitter -> {
      blockAndReportSpamMessageRequest(
          recipientId,
          threadId,
          () -> emitter.onSuccess(Result.success(Unit.INSTANCE)),
          reason -> emitter.onSuccess(Result.failure(reason))
      );
    }).subscribeOn(Schedulers.io());
  }

  public void blockAndReportSpamMessageRequest(@NonNull RecipientId recipientId,
                                               long threadId,
                                               @NonNull Runnable onMessageRequestBlocked,
                                               @NonNull GroupChangeErrorCallback error)
  {
    executor.execute(() -> {
      Recipient recipient = Recipient.resolved(recipientId);
      try {
        RecipientUtil.block(context, recipient);
        PirtchDatabase.messages().insertMessageOutbox(
            OutgoingMessage.reportSpamMessage(recipient, System.currentTimeMillis(), TimeUnit.SECONDS.toMillis(recipient.getExpiresInSeconds())),
            threadId,
            false,
            null
        );
      } catch (GroupChangeException | IOException e) {
        Log.w(TAG, e);
        error.onError(GroupChangeFailureReason.fromException(e));
        return;
      } catch (MmsException e) {
        Log.w(TAG, "Unable to insert report spam message", e);
      }

      Recipient.live(recipientId).refresh();

      AppDependencies.getJobManager().add(new ReportSpamJob(threadId, System.currentTimeMillis()));

      if (PirtchStore.account().isMultiDevice()) {
        AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forBlockAndReportSpam(recipientId));
      }

      onMessageRequestBlocked.run();
    });
  }

  private void reportSpamMessageRequest(@NonNull RecipientId recipientId,
                                        long threadId,
                                        @NonNull Runnable onReported)
  {
    executor.execute(() -> {
      try {
        Recipient recipient = Recipient.resolved(recipientId);
        PirtchDatabase.messages().insertMessageOutbox(
            OutgoingMessage.reportSpamMessage(recipient, System.currentTimeMillis(), TimeUnit.SECONDS.toMillis(recipient.getExpiresInSeconds())),
            threadId,
            false,
            null
        );
      } catch (MmsException e) {
        Log.w(TAG, "Unable to insert report spam message", e);
      }

      AppDependencies.getJobManager().add(new ReportSpamJob(threadId, System.currentTimeMillis()));

      if (PirtchStore.account().isMultiDevice()) {
        AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forReportSpam(recipientId));
      }

      onReported.run();
    });
  }

  @SuppressWarnings("unchecked")
  public @NonNull Single<Result<Unit, GroupChangeFailureReason>> unblockAndAccept(@NonNull RecipientId recipientId) {
    //noinspection CodeBlock2Expr
    return Single.<Result<Unit, GroupChangeFailureReason>>create(emitter -> {
      unblockAndAccept(
          recipientId,
          () -> emitter.onSuccess(Result.success(Unit.INSTANCE))
      );
    }).subscribeOn(Schedulers.io());
  }

  public void unblockAndAccept(@NonNull RecipientId recipientId, @NonNull Runnable onMessageRequestUnblocked) {
    executor.execute(() -> {
      Recipient recipient = Recipient.resolved(recipientId);

      RecipientUtil.unblock(recipient);

      if (PirtchStore.account().isMultiDevice()) {
        AppDependencies.getJobManager().add(MultiDeviceMessageRequestResponseJob.forAccept(recipientId));
      }

      onMessageRequestUnblocked.run();
    });
  }

  private GroupTable.MemberLevel getGroupMemberLevel(@NonNull RecipientId recipientId) {
    return PirtchDatabase.groups()
                         .getGroup(recipientId)
                         .map(g -> g.memberLevel(Recipient.self()))
                         .orElse(GroupTable.MemberLevel.NOT_A_MEMBER);
  }


  @WorkerThread
  private boolean isLegacyThread(@NonNull Recipient recipient) {
    Long threadId = PirtchDatabase.threads().getThreadIdFor(recipient.getId());

    return threadId != null && RecipientUtil.hasSentMessageInThread(threadId);
  }
}
