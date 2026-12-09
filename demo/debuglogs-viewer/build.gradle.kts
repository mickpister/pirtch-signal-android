plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.debuglogsviewer.app"

  defaultConfig {
    applicationId = "org.pirtch.debuglogsviewer.app"
  }
}

dependencies {
  implementation(project(":lib:debuglogs-viewer"))
  implementation(project(":core:util"))
}
