plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.trazo.inkprobe"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 26
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  implementation("androidx.ink:ink-strokes:1.0.0")
  implementation("androidx.ink:ink-brush:1.0.0")
}
