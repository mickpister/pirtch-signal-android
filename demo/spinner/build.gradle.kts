plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.spinnertest"

  defaultConfig {
    applicationId = "org.pirtch.spinnertest"
  }
}

dependencies {
  implementation(project(":lib:spinner"))

  implementation(libs.androidx.sqlite)
  implementation(libs.pirtch.android.database.sqlcipher)
}
