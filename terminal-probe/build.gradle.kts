plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
}

// Kleine App, die nur das Terminal zeigt: zum Ausprobieren, für Bildvergleiche, Bedienproben und Messungen. Wird nicht ausgeliefert.
android {
  namespace = "at.ittrail.werkbank.terminal.probe"
  compileSdk { version = release(37) { minorApiLevel = 2 } }
  defaultConfig {
    applicationId = "at.ittrail.werkbank.terminal.probe"
    minSdk = 29
    targetSdk = 36
    versionCode = 1
    versionName = "1"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }
  buildTypes {
    release {
      // Ungekürzt, damit die Messung hineingreifen kann. Was zählt, ist, dass Android den Code voll übersetzt.
      signingConfig = signingConfigs.getByName("debug")
    }
  }
  // Messen ohne die Bremsen des Entwicklerbaus: ./bau.sh … -Pprobe=release
  testBuildType = providers.gradleProperty("probe").getOrElse("debug")
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
kotlin { compilerOptions { allWarningsAsErrors = true } }

dependencies {
  implementation(project(":terminal"))
  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.foundation)
  implementation(libs.androidx.core)
  implementation(libs.androidx.activity.compose)

  androidTestImplementation(libs.junit)
  androidTestImplementation(libs.test.runner)
  androidTestImplementation(libs.test.ext)
  androidTestImplementation(libs.test.uiautomator)
}
