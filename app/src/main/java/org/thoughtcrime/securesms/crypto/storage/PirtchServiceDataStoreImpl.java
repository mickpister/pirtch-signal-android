package org.thoughtcrime.securesms.crypto.storage;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.whispersystems.pirtchservice.api.PirtchServiceDataStore;
import org.pirtch.core.models.ServiceId;

public final class PirtchServiceDataStoreImpl implements PirtchServiceDataStore {

  private final Context                           context;
  private final PirtchServiceAccountDataStoreImpl aciStore;
  private final PirtchServiceAccountDataStoreImpl pniStore;

  public PirtchServiceDataStoreImpl(@NonNull Context context,
                                    @NonNull PirtchServiceAccountDataStoreImpl aciStore,
                                    @Nullable PirtchServiceAccountDataStoreImpl pniStore)
  {
    this.context  = context;
    this.aciStore = aciStore;
    this.pniStore = pniStore;
  }

  @Override
  public PirtchServiceAccountDataStoreImpl get(@NonNull ServiceId accountIdentifier) {
    if (accountIdentifier.equals(PirtchStore.account().getAci())) {
      return aciStore;
    } else if (accountIdentifier.equals(PirtchStore.account().getPni())) {
      return pni();
    } else {
      throw new IllegalArgumentException("No matching store found for " + accountIdentifier);
    }
  }

  @Override
  public PirtchServiceAccountDataStoreImpl aci() {
    return aciStore;
  }

  @Override
  public @NonNull PirtchServiceAccountDataStoreImpl pni() {
    if (pniStore == null) {
      throw new IllegalStateException("No PNI store! Account has no PNI. Use pniOrNull() on paths that tolerate a phone-number-less account.");
    }
    return pniStore;
  }

  @Override
  public @Nullable PirtchServiceAccountDataStoreImpl pniOrNull() {
    return pniStore;
  }

  @Override
  public boolean isMultiDevice() {
    return PirtchStore.account().isMultiDevice();
  }
}
