// AGP bringt Kotlin selbst mit, aber eine ältere Fassung. Der Eintrag im Klassenpfad hebt sie auf die aus dem Versionskatalog.
buildscript { dependencies { classpath(libs.kotlin.gradle) } }
plugins {
  alias(libs.plugins.android.application) apply false
  alias(libs.plugins.android.library) apply false
  alias(libs.plugins.kotlin.compose) apply false
  alias(libs.plugins.kotlin.parcelize) apply false
}
