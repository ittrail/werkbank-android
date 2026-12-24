plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.parcelize)
}

/** Der Client-Kern liegt daneben; `-Pwerkbank.kern=…` nennt einen anderen Ort */
val kern = file(providers.gradleProperty("werkbank.kern").getOrElse("../../werkbank-client-kern"))
val aar = File(kern, "ausgabe/werkbank-kern.aar")
if (!aar.exists()) throw GradleException("Der Client-Kern ist nicht gebaut: $aar fehlt. Bau ihn mit bau/android.sh im Client-Kern, oder nimm ./bau.sh, das erledigt es mit.")

android {
  namespace = "at.ittrail.werkbank"
  compileSdk { version = release(37) { minorApiLevel = 2 } }
  defaultConfig {
    applicationId = "at.ittrail.werkbank"
    minSdk = 29
    targetSdk = 36
    versionCode = 3
    versionName = "1.0.0"
    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    // Nur, wofür es den Client-Kern gibt. Andere Bibliotheken bringen mehr mit, und auf so einem Gerät ließe sich die App einspielen und stürzte beim Start ab.
    ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    // Womit die Demo beginnt. `-Pwerkbank.szene=viele` baut eine Ausgabe zum Messen, siehe pruefung/tempo.sh
    buildConfigField("String", "SCENE", "\"${providers.gradleProperty("werkbank.szene").getOrElse("voll")}\"")
  }
  // Die Sprache lässt sich in der App umstellen, darum muss auch die andere immer da sein
  bundle { language { enableSplit = false } }
  androidResources { localeFilters += listOf("en", "de") }
  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Nur zum Ausprobieren auf eigenen Geräten. Der Schlüssel für die Veröffentlichung liegt nicht hier.
      signingConfig = signingConfigs.getByName("debug")
    }
  }
  buildFeatures { compose = true; buildConfig = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
  lint { warningsAsErrors = false; abortOnError = true; checkDependencies = true }
  packaging { resources.excludes += listOf("META-INF/{AL2.0,LGPL2.1}", "META-INF/*.version", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
}
kotlin { compilerOptions { allWarningsAsErrors = true } }
composeCompiler { stabilityConfigurationFiles.add(layout.projectDirectory.file("stabil.txt")) }

val texts = tasks.register<TextsTask>("texts") {
  sources.from(rootProject.file("texte"), File(kern, "texte"))
}
val design = tasks.register<DesignTask>("design") { source.set(File(kern, "gestaltung")) }
val licences = tasks.register<LicencesTask>("licences") {
  sources.from(file("lizenzen"), rootProject.file("terminal/LICENSES"), File(kern, "gestaltung/schriften"), File(kern, "ausgabe/lizenzen"))
}
androidComponents.onVariants { v ->
  if (v.buildType == "release") licences.configure { groups.set(v.runtimeConfiguration.incoming.resolutionResult.rootComponent.map(::groupsOf)) }
  v.sources.res?.addGeneratedSourceDirectory(design) { it.resources }
  v.sources.assets?.addGeneratedSourceDirectory(licences) { it.assets }
  v.sources.kotlin?.addStaticSourceDirectory(File(kern, "gestaltung/kotlin").path)
  v.sources.res?.addGeneratedSourceDirectory(texts) { it.resources }
  v.sources.kotlin?.addGeneratedSourceDirectory(texts) { it.code }
}

dependencies {
  implementation(files(aar))
  // Eine AAR als Datei bringt nicht mit, was sie selbst braucht
  implementation(libs.jna) { artifact { type = "aar" } }
  implementation(libs.coroutines.android)
  rootProject.findProject(":terminal")?.let { implementation(it) }

  implementation(platform(libs.compose.bom))
  implementation(libs.compose.ui)
  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.androidx.core)
  implementation(libs.androidx.splashscreen)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.lifecycle.compose)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.webkit)
  implementation(libs.androidx.profileinstaller)
  implementation(libs.camera.core)
  implementation(libs.camera.camera2)
  implementation(libs.camera.lifecycle)
  implementation(libs.camera.compose)
  implementation(libs.media3.exoplayer)
  implementation(libs.media3.ui.compose)
  implementation(libs.zxing.cpp)

  constraints {
    // Die Testwerkzeuge verlangen neuere Ausgaben, als über CameraX hereinkommen, und Test und App müssen dieselben tragen
    implementation(libs.concurrent.futures); implementation(libs.concurrent.futures.ktx); implementation(libs.errorprone.annotations)
  }

  testImplementation(libs.junit)
  testImplementation(libs.coroutines.test)
  androidTestImplementation(platform(libs.compose.bom))
  androidTestImplementation(libs.compose.test.junit4)
  androidTestImplementation(libs.compose.test.accessibility)
  androidTestImplementation(libs.test.runner)
  androidTestImplementation(libs.test.ext)
  androidTestImplementation(libs.test.uiautomator)
  androidTestImplementation(libs.espresso.core)
  debugImplementation(libs.compose.test.manifest)
}
