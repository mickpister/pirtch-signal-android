package org.pirtch.network.config

import okhttp3.ConnectionSpec

/**
 * Configuration for reach the SVR2 service.
 */
class PirtchSvr2Url(
  url: String,
  trustStore: TrustStore,
  hostHeader: String? = null,
  connectionSpec: ConnectionSpec? = null
) : PirtchUrl(url, hostHeader, trustStore, connectionSpec)
