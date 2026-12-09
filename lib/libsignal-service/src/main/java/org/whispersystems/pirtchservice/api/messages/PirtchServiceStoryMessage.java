package org.whispersystems.pirtchservice.api.messages;


import org.whispersystems.pirtchservice.internal.push.BodyRange;

import java.util.List;
import java.util.Optional;

public class PirtchServiceStoryMessage {
  private final Optional<byte[]>                      profileKey;
  private final Optional<PirtchServiceGroupV2>        groupContext;
  private final Optional<PirtchServiceAttachment>     fileAttachment;
  private final Optional<PirtchServiceTextAttachment> textAttachment;
  private final Optional<Boolean>                     allowsReplies;
  private final Optional<List<BodyRange>>             bodyRanges;

  private PirtchServiceStoryMessage(byte[] profileKey,
                                    PirtchServiceGroupV2 groupContext,
                                    PirtchServiceAttachment fileAttachment,
                                    PirtchServiceTextAttachment textAttachment,
                                    boolean allowsReplies,
                                    List<BodyRange> bodyRanges)
  {
    this.profileKey     = Optional.ofNullable(profileKey);
    this.groupContext   = Optional.ofNullable(groupContext);
    this.fileAttachment = Optional.ofNullable(fileAttachment);
    this.textAttachment = Optional.ofNullable(textAttachment);
    this.allowsReplies  = Optional.of(allowsReplies);
    this.bodyRanges     = Optional.ofNullable(bodyRanges);
  }

  public static PirtchServiceStoryMessage forFileAttachment(byte[] profileKey,
                                                            PirtchServiceGroupV2 groupContext,
                                                            PirtchServiceAttachment fileAttachment,
                                                            boolean allowsReplies,
                                                            List<BodyRange> bodyRanges)
  {
    return new PirtchServiceStoryMessage(profileKey, groupContext, fileAttachment, null, allowsReplies, bodyRanges);
  }

  public static PirtchServiceStoryMessage forTextAttachment(byte[] profileKey,
                                                            PirtchServiceGroupV2 groupContext,
                                                            PirtchServiceTextAttachment textAttachment,
                                                            boolean allowsReplies,
                                                            List<BodyRange> bodyRanges)
  {
    return new PirtchServiceStoryMessage(profileKey, groupContext, null, textAttachment, allowsReplies, bodyRanges);
  }

  public Optional<byte[]> getProfileKey() {
    return profileKey;
  }

  public Optional<PirtchServiceGroupV2> getGroupContext() {
    return groupContext;
  }

  public Optional<PirtchServiceAttachment> getFileAttachment() {
    return fileAttachment;
  }

  public Optional<PirtchServiceTextAttachment> getTextAttachment() {
    return textAttachment;
  }

  public Optional<Boolean> getAllowsReplies() {
    return allowsReplies;
  }

  public Optional<List<BodyRange>> getBodyRanges() {
    return bodyRanges;
  }
}
