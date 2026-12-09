/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.keyvalue

import org.pirtch.network.config.PirtchProxy
import org.pirtch.storage.keyvalue.ProxyValues

/** The last-chosen proxy, whether or not it's currently enabled. */
val ProxyValues.proxy: PirtchProxy?
  get() = proxyHost?.let { PirtchProxy(it, proxyPort) }

fun ProxyValues.enableProxy(proxy: PirtchProxy) {
  enableProxy(proxy.host, proxy.port)
}
