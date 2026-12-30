plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
  namespace = "app.smartiptv"; compileSdk = 34
  defaultConfig { applicationId = "app.smartiptv"; minSdk = 23; targetSdk = 34; versionCode = 1; versionName = "0.1" }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  kotlinOptions { jvmTarget = "17" }
}
dependencies {
  implementation("androidx.media3:media3-exoplayer:1.4.1")
  implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
  implementation("androidx.media3:media3-ui:1.4.1")
  implementation("androidx.work:work-runtime-ktx:2.9.1")
  implementation("io.coil-kt:coil:2.7.0")
}