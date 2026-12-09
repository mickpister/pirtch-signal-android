package org.whispersystems.pirtchservice.api.storage;

import org.junit.Test;
import org.pirtch.core.models.storageservice.StorageItemKey;
import org.signal.libsignal.protocol.InvalidKeyException;
import org.whispersystems.pirtchservice.internal.util.Util;

import static org.junit.Assert.assertArrayEquals;

public class PirtchStorageCipherTest {

  @Test
  public void symmetry() throws InvalidKeyException {
    StorageItemKey key  = new StorageItemKey(Util.getSecretBytes(32));
    byte[]         data = Util.getSecretBytes(1337);

    byte[] ciphertext = PirtchStorageCipher.encrypt(key, data);
    byte[] plaintext  = PirtchStorageCipher.decrypt(key, ciphertext);

    assertArrayEquals(data, plaintext);
  }

  @Test(expected = InvalidKeyException.class)
  public void badKeyOnDecrypt() throws InvalidKeyException {
    StorageItemKey key  = new StorageItemKey(Util.getSecretBytes(32));
    byte[]         data = Util.getSecretBytes(1337);

    byte[] badKey = key.serialize().clone();
    badKey[0] += 1;

    byte[] ciphertext = PirtchStorageCipher.encrypt(key, data);
    byte[] plaintext  = PirtchStorageCipher.decrypt(new StorageItemKey(badKey), ciphertext);
  }
}
