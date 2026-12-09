plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.apng"
}

dependencies {
  implementation(project(":core:util"))
  testImplementation(testLibs.junit.junit)
  testImplementation(testLibs.robolectric.robolectric)
}
