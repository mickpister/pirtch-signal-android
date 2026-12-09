plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.qrtest"

  defaultConfig {
    applicationId = "org.pirtch.qrtest"
  }
}

dependencies {
  implementation(project(":lib:qr"))

  implementation(libs.google.zxing.android.integration)
  implementation(libs.google.zxing.core)
}
