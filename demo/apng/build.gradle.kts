plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.apng.demo"

  defaultConfig {
    applicationId = "org.pirtch.apng"
  }
}

dependencies {
  implementation(project(":lib:apng"))
}
