plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.devicetransfer"
}

dependencies {
  implementation(project(":core:util"))
  implementation(libs.libsignal.android)

  testImplementation(testLibs.robolectric.robolectric) {
    exclude(group = "com.google.protobuf", module = "protobuf-java")
  }
  testImplementation(testFixtures(project(":lib:libsignal-service")))
}
