pluginManagement {
  repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
  repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
  repositories { google(); mavenCentral() }
}
rootProject.name = "werkbank-android"

include(":app")
// Das Terminal entsteht auf einem eigenen Zweig
if (file("terminal/build.gradle.kts").exists()) include(":terminal")
if (file("terminal-probe/build.gradle.kts").exists()) include(":terminal-probe")
