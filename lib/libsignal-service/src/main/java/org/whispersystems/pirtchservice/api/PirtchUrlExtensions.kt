/*
 * Copyright 2024 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.whispersystems.pirtchservice.api

import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import org.pirtch.network.config.PirtchServiceConfiguration
import org.pirtch.network.config.PirtchUrl
import org.pirtch.network.config.TrustStore
import org.pirtch.network.util.Tls12SocketFactory
import org.pirtch.network.util.TlsProxySocketFactory
import org.whispersystems.pirtchservice.internal.util.BlacklistingTrustManager
import org.whispersystems.pirtchservice.internal.util.Util
import java.security.KeyManagementException
import java.security.NoSuchAlgorithmException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.X509TrustManager

/**
 * Select a a URL at random to use.
 */
fun <T : PirtchUrl> Array<T>.chooseUrl(): T {
  return this[(Math.random() * size).toInt()]
}

/**
 * Build and configure an [OkHttpClient] as defined by the target [PirtchUrl] and provided [configuration].
 */
fun <T : PirtchUrl> T.buildOkHttpClient(configuration: PirtchServiceConfiguration): OkHttpClient {
  val (socketFactory, trustManager) = createTlsSocketFactory(this.trustStore)

  val builder = OkHttpClient.Builder()
    .sslSocketFactory(socketFactory, trustManager)
    .connectionSpecs(this.connectionSpecs.orElse(Util.immutableList(ConnectionSpec.RESTRICTED_TLS)))
    .retryOnConnectionFailure(false)
    .readTimeout(30, TimeUnit.SECONDS)
    .connectTimeout(30, TimeUnit.SECONDS)

  for (interceptor in configuration.networkInterceptors) {
    builder.addInterceptor(interceptor)
  }

  if (configuration.pirtchProxy.isPresent) {
    val proxy = configuration.pirtchProxy.get()
    builder.socketFactory(TlsProxySocketFactory(proxy.host, proxy.port, configuration.dns))
  }

  return builder.build()
}

private fun createTlsSocketFactory(trustStore: TrustStore): Pair<SSLSocketFactory, X509TrustManager> {
  return try {
    val context = SSLContext.getInstance("TLS")
    val trustManagers = BlacklistingTrustManager.createFor(trustStore)
    context.init(null, trustManagers, null)
    Tls12SocketFactory(context.socketFactory) to trustManagers[0] as X509TrustManager
  } catch (e: NoSuchAlgorithmException) {
    throw AssertionError(e)
  } catch (e: KeyManagementException) {
    throw AssertionError(e)
  }
}
