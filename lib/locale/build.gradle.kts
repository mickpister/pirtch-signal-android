plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.locale"
}

dependencies {
  implementation(project(":core:util"))

  api(libs.google.play.feature.delivery)
  implementation(libs.google.play.services.base)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.play.services)

  testImplementation(testLibs.assertk)
  testImplementation(testLibs.mockk)
  testImplementation(testLibs.kotlinx.coroutines.test)
}
