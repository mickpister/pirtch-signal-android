plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.paging"
}

dependencies {
  implementation(project(":core:util"))
  implementation(libs.kotlinx.coroutines.core)
}
