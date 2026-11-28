import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

// Release signing key. It lives OUTSIDE the repo (never commit it): keep a backup, because
// updates to an installed release build must be signed with this same key.
val keystoreProps = Properties().apply {
  val f = file("${System.getProperty("user.home")}/.android/odia-voice-chat/keystore.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}

android {
  namespace = "com.aaryan.odiachat"
  compileSdk = 36

  defaultConfig {
    applicationId = "com.aaryan.odiachat"
    minSdk = 29
    targetSdk = 35
    versionCode = 13
    versionName = "1.11"
  }

  signingConfigs {
    if (keystoreProps.isNotEmpty()) {
      create("release") {
        storeFile = file(keystoreProps.getProperty("storeFile"))
        storePassword = keystoreProps.getProperty("storePassword")
        keyAlias = keystoreProps.getProperty("keyAlias")
        keyPassword = keystoreProps.getProperty("keyPassword")
      }
    }
  }

  buildTypes {
    release {
      // No code shrinking: keeps the TFLite/CameraX libraries safe and the build simple.
      isMinifyEnabled = false
      signingConfig = signingConfigs.findByName("release")
    }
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
