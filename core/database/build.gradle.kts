/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.core.database"
}

dependencies {
  api(project(":core:util-jvm"))
  api(libs.androidx.sqlite)
  implementation(project(":core:util"))

  testImplementation(testLibs.assertk)
  testImplementation(libs.androidx.sqlite.framework)
}
