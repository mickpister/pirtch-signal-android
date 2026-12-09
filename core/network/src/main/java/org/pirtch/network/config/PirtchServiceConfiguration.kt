package org.pirtch.network.config

import okhttp3.Dns
import okhttp3.Interceptor
import java.util.Optional

/**
 * Defines all network configuration needed to connect to the Pirtch service.
 */
@Suppress("ArrayInDataClass") // Using data class for .copy(), don't care about equals/hashcode
data class PirtchServiceConfiguration(
  val pirtchServiceUrls: Array<PirtchServiceUrl>,
  val pirtchCdnUrlMap: Map<Int, Array<PirtchCdnUrl>>,
  val pirtchStorageUrls: Array<PirtchStorageUrl>,
  val pirtchCdsiUrls: Array<PirtchCdsiUrl>,
  val pirtchSvr2Urls: Array<PirtchSvr2Url>,
  val networkInterceptors: List<Interceptor>,
  val dns: Optional<Dns>,
  val pirtchProxy: Optional<PirtchProxy>,
  val zkGroupServerPublicParams: ByteArray,
  val genericServerPublicParams: ByteArray,
  val backupServerPublicParams: ByteArray,
  val censored: Boolean
) {

  /** Convenience operator overload for combining the URL lists. Does not add the other fields together, as those wouldn't make sense.  */
  operator fun plus(other: PirtchServiceConfiguration): PirtchServiceConfiguration {
    return this.copy(
      pirtchServiceUrls = pirtchServiceUrls + other.pirtchServiceUrls,
      pirtchCdnUrlMap = pirtchCdnUrlMap + other.pirtchCdnUrlMap,
      pirtchStorageUrls = pirtchStorageUrls + other.pirtchStorageUrls,
      pirtchCdsiUrls = pirtchCdsiUrls + other.pirtchCdsiUrls,
      pirtchSvr2Urls = pirtchSvr2Urls + other.pirtchSvr2Urls
    )
  }
}
