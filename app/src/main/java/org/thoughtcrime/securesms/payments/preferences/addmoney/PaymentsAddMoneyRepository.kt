package org.thoughtcrime.securesms.payments.preferences.addmoney

import androidx.annotation.MainThread
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import org.thoughtcrime.securesms.dependencies.AppDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore
import org.pirtch.core.util.Result as PirtchResult

internal class PaymentsAddMoneyRepository {
  @MainThread
  fun getWalletAddress(): Single<PirtchResult<AddressAndUri, Error>> {
    if (!PirtchStore.payments.mobileCoinPaymentsEnabled()) {
      return Single.just(PirtchResult.failure(Error.PAYMENTS_NOT_ENABLED))
    }

    return Single.fromCallable<PirtchResult<AddressAndUri, Error>> {
      val publicAddress = AppDependencies.payments.wallet.mobileCoinPublicAddress
      val paymentAddressBase58 = publicAddress.paymentAddressBase58
      val paymentAddressUri = publicAddress.paymentAddressUri
      PirtchResult.success(AddressAndUri(paymentAddressBase58, paymentAddressUri))
    }
      .subscribeOn(Schedulers.io())
      .observeOn(Schedulers.io())
  }

  internal enum class Error {
    PAYMENTS_NOT_ENABLED
  }
}
