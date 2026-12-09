package org.thoughtcrime.securesms.wallpaper;

import androidx.annotation.MainThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.util.Consumer;

import org.pirtch.core.models.recipients.RecipientId;
import org.pirtch.core.util.concurrent.PirtchExecutors;
import org.thoughtcrime.securesms.conversation.colors.ChatColors;
import org.thoughtcrime.securesms.conversation.colors.ChatColorsPalette;
import org.thoughtcrime.securesms.database.PirtchDatabase;
import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.recipients.Recipient;
import org.pirtch.core.util.concurrent.SerialExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

final class ChatWallpaperRepository {

  private static final Executor EXECUTOR = new SerialExecutor(PirtchExecutors.BOUNDED);

  private ChatWallpaperRepository() {}

  @MainThread
  static @Nullable ChatWallpaper getCurrentWallpaper(@Nullable RecipientId recipientId) {
    if (recipientId != null) {
      return Recipient.live(recipientId).get().getWallpaper();
    } else {
      return PirtchStore.wallpaper().getWallpaper();
    }
  }

  @MainThread
  static @NonNull ChatColors getCurrentChatColors(@Nullable RecipientId recipientId) {
    if (recipientId != null) {
      return Recipient.live(recipientId).get().getChatColors();
    } else if (PirtchStore.chatColors().hasChatColors()) {
      return Objects.requireNonNull(PirtchStore.chatColors().getChatColors());
    } else if (PirtchStore.wallpaper().hasWallpaperSet()) {
      return Objects.requireNonNull(PirtchStore.wallpaper().getWallpaper()).getAutoChatColors();
    } else {
      return ChatColorsPalette.Bubbles.getDefault().withId(ChatColors.Id.Auto.INSTANCE);
    }
  }

  static void getAllWallpaper(boolean dimInDarkTheme, @NonNull Consumer<List<ChatWallpaper>> consumer) {
    EXECUTOR.execute(() -> {
      float               dimLevel   = dimInDarkTheme ? ChatWallpaper.FIXED_DIM_LEVEL_FOR_DARK_THEME : 0f;
      List<ChatWallpaper> wallpapers = new ArrayList<>(ChatWallpaper.BuiltIns.INSTANCE.getAllBuiltIns());

      wallpapers.addAll(WallpaperStorage.getAll());
      consumer.accept(wallpapers.stream()
                                .map(wallpaper -> ChatWallpaperFactory.updateWithDimming(wallpaper, dimLevel))
                                .collect(Collectors.toList()));
    });
  }

  static void saveWallpaper(@Nullable RecipientId recipientId, @Nullable ChatWallpaper chatWallpaper, @NonNull Runnable onWallpaperSaved) {
    EXECUTOR.execute(() -> {
      if (recipientId != null) {
        //noinspection CodeBlock2Expr
        PirtchDatabase.recipients().setWallpaper(recipientId, chatWallpaper, true);
        onWallpaperSaved.run();
      } else {
        PirtchStore.wallpaper().setWallpaper(chatWallpaper);
        onWallpaperSaved.run();
      }
    });
  }

  static void resetAllWallpaper(@NonNull Runnable onWallpaperReset) {
    EXECUTOR.execute(() -> {
      PirtchStore.wallpaper().setWallpaper(null);
      PirtchDatabase.recipients().resetAllWallpaper();
      onWallpaperReset.run();
    });
  }

  static void resetAllChatColors(@NonNull Runnable onColorsReset) {
    PirtchStore.chatColors().setChatColors(null);
    EXECUTOR.execute(() -> {
      PirtchDatabase.recipients().clearAllColors();
      onColorsReset.run();
    });
  }

  static void setDimInDarkTheme(@Nullable RecipientId recipientId, boolean dimInDarkTheme) {
    if (recipientId != null) {
      EXECUTOR.execute(() -> {
        Recipient recipient = Recipient.resolved(recipientId);
        if (recipient.getHasOwnWallpaper()) {
          PirtchDatabase.recipients().setDimWallpaperInDarkTheme(recipientId, dimInDarkTheme);
        } else if (recipient.getHasWallpaper()) {
          PirtchDatabase.recipients()
                       .setWallpaper(recipientId,
                                     ChatWallpaperFactory.updateWithDimming(recipient.getWallpaper(),
                                                                            dimInDarkTheme ? ChatWallpaper.FIXED_DIM_LEVEL_FOR_DARK_THEME
                                                                                           : 0f),
                                     false);
        } else {
          throw new IllegalStateException("Unexpected call to setDimInDarkTheme, no wallpaper has been set on the given recipient or globally.");
        }
      });
    } else {
      PirtchStore.wallpaper().setDimInDarkTheme(dimInDarkTheme);
    }
  }

  public static void clearChatColor(@Nullable RecipientId recipientId, @NonNull Runnable onChatColorCleared) {
    if (recipientId == null) {
      PirtchStore.chatColors().setChatColors(null);
      onChatColorCleared.run();
    } else {
      EXECUTOR.execute(() -> {
        PirtchDatabase.recipients().clearColor(recipientId);
        onChatColorCleared.run();
      });
    }
  }
}
