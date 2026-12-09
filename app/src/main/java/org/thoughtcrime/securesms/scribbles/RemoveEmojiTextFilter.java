package org.thoughtcrime.securesms.scribbles;

import androidx.annotation.NonNull;

import org.pirtch.imageeditor.core.HiddenEditText;
import org.pirtch.emoji.EmojiUtil;

class RemoveEmojiTextFilter implements HiddenEditText.TextFilter {
  @Override
  public String filter(@NonNull String text) {
    return EmojiUtil.stripEmoji(text);
  }
}
