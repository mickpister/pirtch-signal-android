package org.thoughtcrime.securesms.payments.backup;

import androidx.annotation.NonNull;

import org.thoughtcrime.securesms.keyvalue.PirtchStore;
import org.thoughtcrime.securesms.payments.Mnemonic;

public final class PaymentsRecoveryRepository {
  public @NonNull Mnemonic getMnemonic() {
    return PirtchStore.payments().getPaymentsMnemonic();
  }
}
