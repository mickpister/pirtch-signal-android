plugins {
  id("pirtch-sample-app")
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "org.pirtch.pagingtest"

  defaultConfig {
    applicationId = "org.pirtch.pagingtest"
  }
}

dependencies {
  implementation(project(":lib:paging"))
}
