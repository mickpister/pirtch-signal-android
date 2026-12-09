package org.whispersystems.pirtchservice.api.util;

import org.pirtch.core.util.UuidUtil;
import org.whispersystems.pirtchservice.api.InvalidMessageStructureException;
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachmentPointer;
import org.whispersystems.pirtchservice.api.messages.PirtchServiceAttachmentRemoteId;
import org.whispersystems.pirtchservice.internal.push.AttachmentPointer;

import java.io.IOException;
import java.util.Optional;

import okio.ByteString;

public final class AttachmentPointerUtil {
  public static PirtchServiceAttachmentPointer createPirtchAttachmentPointer(byte[] pointer) throws InvalidMessageStructureException, IOException {
    return createPirtchAttachmentPointer(AttachmentPointer.ADAPTER.decode(pointer));
  }

  public static PirtchServiceAttachmentPointer createPirtchAttachmentPointer(AttachmentPointer pointer) throws InvalidMessageStructureException {
    if (pointer.cdnNumber == null) {
      throw new InvalidMessageStructureException("AttachmentPointer CDN number not set");
    }

    if (pointer.key == null) {
      throw new InvalidMessageStructureException("AttachmentPointer key not set");
    }

    return new PirtchServiceAttachmentPointer(pointer.cdnNumber,
                                              PirtchServiceAttachmentRemoteId.from(pointer),
                                              pointer.contentType,
                                              pointer.key.toByteArray(),
                                              pointer.size != null ? Optional.of(pointer.size) : Optional.empty(),
                                              pointer.thumbnail != null ? Optional.of(pointer.thumbnail.toByteArray()): Optional.empty(),
                                              pointer.width != null ? pointer.width : 0,
                                              pointer.height != null ? pointer.height : 0,
                                              pointer.digest != null ? Optional.of(pointer.digest.toByteArray()) : Optional.empty(),
                                              pointer.incrementalMac != null ? Optional.of(pointer.incrementalMac.toByteArray()) : Optional.empty(),
                                              pointer.chunkSize != null ? pointer.chunkSize : 0,
                                              pointer.fileName != null ? Optional.of(pointer.fileName) : Optional.empty(),
                                              ((pointer.flags != null ? pointer.flags : 0) & AttachmentPointer.Flags.VOICE_MESSAGE.getValue()) != 0,
                                              ((pointer.flags != null ? pointer.flags : 0) & AttachmentPointer.Flags.BORDERLESS.getValue()) != 0,
                                              ((pointer.flags != null ? pointer.flags : 0) & AttachmentPointer.Flags.GIF.getValue()) != 0,
                                              pointer.caption != null && !pointer.caption.isEmpty() ? Optional.of(pointer.caption) : Optional.empty(),
                                              pointer.blurHash != null ? Optional.of(pointer.blurHash) : Optional.empty(),
                                              pointer.uploadTimestamp != null ? pointer.uploadTimestamp : 0,
                                              UuidUtil.fromByteStringOrNull(pointer.clientUuid),
                                              pointer.audioWaveform != null ? pointer.audioWaveform.toByteArray() : null,
                                              pointer.audioDurationSeconds);
  }

  public static AttachmentPointer createAttachmentPointer(PirtchServiceAttachmentPointer attachment) {
    AttachmentPointer.Builder builder = new AttachmentPointer.Builder()
                                                             .cdnNumber(attachment.getCdnNumber())
                                                             .contentType(attachment.getContentType())
                                                             .key(ByteString.of(attachment.getKey()))
                                                             .digest(ByteString.of(attachment.getDigest().get()))
                                                             .size(attachment.getSize().get())
                                                             .uploadTimestamp(attachment.getUploadTimestamp());

    if (attachment.getIncrementalDigest().isPresent()) {
      builder.incrementalMac(ByteString.of(attachment.getIncrementalDigest().get()));
    }

    if (attachment.getIncrementalMacChunkSize() > 0) {
      builder.chunkSize(attachment.getIncrementalMacChunkSize());
    }

    if (attachment.getRemoteId() instanceof PirtchServiceAttachmentRemoteId.V2) {
      builder.cdnId(((PirtchServiceAttachmentRemoteId.V2) attachment.getRemoteId()).getCdnId());
    }

    if (attachment.getRemoteId() instanceof PirtchServiceAttachmentRemoteId.V4) {
      builder.cdnKey(((PirtchServiceAttachmentRemoteId.V4) attachment.getRemoteId()).getCdnKey());
    }

    if (attachment.getFileName().isPresent()) {
      builder.fileName(attachment.getFileName().get());
    }

    if (attachment.getPreview().isPresent()) {
      builder.thumbnail(ByteString.of(attachment.getPreview().get()));
    }

    if (attachment.getWidth() > 0) {
      builder.width(attachment.getWidth());
    }

    if (attachment.getHeight() > 0) {
      builder.height(attachment.getHeight());
    }

    int flags = 0;

    if (attachment.getVoiceNote()) {
      flags |= AttachmentPointer.Flags.VOICE_MESSAGE.getValue();
    }

    if (attachment.isBorderless()) {
      flags |= AttachmentPointer.Flags.BORDERLESS.getValue();
    }

    if (attachment.isGif()) {
      flags |= AttachmentPointer.Flags.GIF.getValue();
    }

    builder.flags(flags);

    if (attachment.getCaption().isPresent()) {
      builder.caption(attachment.getCaption().get());
    }

    if (attachment.getBlurHash().isPresent()) {
      builder.blurHash(attachment.getBlurHash().get());
    }

    if (attachment.getUuid() != null) {
      builder.clientUuid(UuidUtil.toByteString(attachment.getUuid()));
    }

    if (attachment.getAudioWaveform() != null) {
      builder.audioWaveform(ByteString.of(attachment.getAudioWaveform()));
    }

    if (attachment.getAudioDurationSeconds() != null) {
      builder.audioDurationSeconds(attachment.getAudioDurationSeconds());
    }

    return builder.build();
  }
}
