/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.thoughtcrime.securesms.testutil

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.rules.ExternalResource
import org.pirtch.remoteconfig.RemoteConfig
import org.pirtch.storage.keyvalue.KeyValueDataSet
import org.pirtch.storage.keyvalue.KeyValueStore
import org.pirtch.storage.keyvalue.MockKeyValuePersistentStorage
import org.thoughtcrime.securesms.dependencies.AppRemoteConfigDependencies
import org.thoughtcrime.securesms.keyvalue.PirtchStore

/**
 * Installs a real [PirtchStore] backed by in-memory storage, letting tests arrange and assert on actual
 * stored state rather than stubbing interactions. Use [MockPirtchStoreRule] instead when you need
 * interaction-based mocking.
 */
class PirtchStoreRule : ExternalResource() {

  override fun before() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    PirtchStore.testInject(PirtchStore(application, KeyValueStore(MockKeyValuePersistentStorage.withDataSet(KeyValueDataSet()), DirectExecutor())))
    RemoteConfig.initDependencies(AppRemoteConfigDependencies)
  }

  override fun after() {
    PirtchStore.testInject(null)
  }
}
