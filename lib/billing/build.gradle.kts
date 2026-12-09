plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.billing"
}

dependencies {
  lintChecks(project(":lintchecks"))

  implementation(libs.android.billing)
  implementation(project(":core:util"))
}
