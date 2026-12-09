plugins {
  id("pirtch-library")
}

android {
  namespace = "org.pirtch.spinner"
}

dependencies {
  implementation(project(":core:util"))
  implementation(project(":core:database"))

  implementation(libs.jknack.handlebars)
  implementation(libs.nanohttpd.webserver)
  implementation(libs.nanohttpd.websocket)
  implementation(libs.androidx.sqlite)

  testImplementation(testLibs.junit.junit)
}
