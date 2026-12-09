plugins {
  id("pirtch-library")
  id("kotlin-parcelize")
}

android {
  namespace = "org.pirtch.remoteconfig"

  testFixtures {
    enable = true
  }
}

dependencies {
  api(project(":lib:network"))
  api(project(":lib:storage"))
  implementation(project(":core:util-jvm"))
  implementation(project(":core:serialization"))

  testImplementation(libs.kotlin.reflect)

  testFixturesImplementation(testFixtures(project(":lib:storage")))
}
