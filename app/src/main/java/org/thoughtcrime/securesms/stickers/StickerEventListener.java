package org.thoughtcrime.securesms.stickers;

import androidx.annotation.NonNull;

import org.pirtch.core.models.database.StickerRecord;

public interface StickerEventListener {
  void onStickerSelected(@NonNull StickerRecord sticker);

  void onStickerManagementClicked();
}
