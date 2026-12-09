/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

plugins {
  id("pirtch-library")
  id("com.squareup.wire")
}

android {
  namespace = "org.pirtch.storage"

  testFixtures {
    enable = true
  }
}

wire {
  kotlin {
    javaInterop = true
  }

  sourcePath {
    srcDir("src/main/protowire")
  }
}

dependencies {
  implementation(project(":core:util"))
  implementation(project(":core:database"))
  implementation(project(":core:util-jvm"))

  implementation(libs.pirtch.android.database.sqlcipher)
  implementation(libs.androidx.sqlite)
  implementation(libs.androidx.preference)
  implementation(libs.kotlinx.coroutines.core)

  testImplementation(testLibs.assertk)
  testImplementation(libs.androidx.sqlite.framework)
}
