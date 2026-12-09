package org.thoughtcrime.securesms.stickers;

import androidx.annotation.NonNull;

import com.bumptech.glide.Priority;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.data.DataFetcher;

import org.pirtch.core.util.logging.Log;
import org.pirtch.core.util.Hex;
import org.signal.libsignal.protocol.InvalidMessageException;
import org.whispersystems.pirtchservice.api.PirtchServiceMessageReceiver;

import java.io.IOException;
import java.io.InputStream;

/**
 * Downloads a sticker remotely. Used with Glide.
 */
public final class StickerRemoteUriFetcher implements DataFetcher<InputStream> {

  private static final String TAG = Log.tag(StickerRemoteUriFetcher.class);

  private final PirtchServiceMessageReceiver receiver;
  private final StickerRemoteUri stickerUri;

  public StickerRemoteUriFetcher(@NonNull PirtchServiceMessageReceiver receiver, @NonNull StickerRemoteUri stickerUri) {
    this.receiver   = receiver;
    this.stickerUri = stickerUri;
  }

  @Override
  public void loadData(@NonNull Priority priority, @NonNull DataCallback<? super InputStream> callback) {
    try {
      byte[]      packIdBytes  = Hex.fromStringCondensed(stickerUri.getPackId());
      byte[]      packKeyBytes = Hex.fromStringCondensed(stickerUri.getPackKey());
      InputStream stream       = receiver.retrieveSticker(packIdBytes, packKeyBytes, stickerUri.getStickerId());

      callback.onDataReady(stream);
    } catch (IOException | InvalidMessageException e) {
      callback.onLoadFailed(e);
    }
  }

  @Override
  public void cleanup() {

  }

  @Override
  public void cancel() {
    Log.d(TAG, "Canceled.");
  }

  @Override
  public @NonNull Class<InputStream> getDataClass() {
    return InputStream.class;
  }

  @Override
  public @NonNull DataSource getDataSource() {
    return DataSource.REMOTE;
  }
}
