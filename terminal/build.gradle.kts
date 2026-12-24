plugins {
  alias(libs.plugins.android.library)
  alias(libs.plugins.kotlin.compose)
}

android {
  namespace = "at.ittrail.werkbank.terminal"
  compileSdk { version = release(37) { minorApiLevel = 2 } }
  defaultConfig {
    minSdk = 29
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    consumerProguardFiles("consumer-rules.pro")
  }
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  lint { abortOnError = true }
  testOptions {
    unitTests.all {
      // Ordner mit frisch erzeugten Vergleichsströmen, siehe pruefung/xterm.mjs
      it.systemProperty("stroeme", providers.gradleProperty("stroeme").getOrElse(""))
      it.testLogging { showStandardStreams = true; exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
      it.maxHeapSize = "1g"
    }
  }
}
kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.foundation)
  implementation(libs.androidx.core)
  implementation(libs.coroutines.android)
  testImplementation(libs.junit)
  androidTestImplementation(libs.junit)
  androidTestImplementation(libs.test.runner)
  androidTestImplementation(libs.test.ext)
}
