plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "com.aaryan.odiachat"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.aaryan.odiachat"
    minSdk = 29
    targetSdk = 35
    versionCode = 1
    versionName = "0.1"
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures { compose = true }
}

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.process)    // "is the app on screen?" for the camera skill
  implementation(libs.androidx.camera.camera2)       // CameraX: snapshots for the take_photo skill
  implementation(libs.androidx.camera.lifecycle)
  implementation(libs.androidx.security.crypto)  // EncryptedSharedPreferences for the API key
  implementation(libs.litert)  // TFLite runtime (no Google Play Services needed) for the wake word models

  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material.icons.core)
  // Switches between bottom bar (phone) and navigation rail (tablet / unfolded foldable).
  implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
