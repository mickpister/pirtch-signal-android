plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.donations.app"

  defaultConfig {
    applicationId = "org.pirtch.donations.app"
  }
}

dependencies {
  implementation(project(":lib:donations"))
  implementation(project(":core:util"))
}
