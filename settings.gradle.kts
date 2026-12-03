// `-PcoreOnly=true` builds just the pure-Kotlin module (no Android SDK / Google Maven needed).
// `-PdesktopOnly=true` builds the desktop app (core + desktop; no Android SDK needed), e.g. on a Mac:
//   ./gradlew -PdesktopOnly=true :desktop:run
val coreOnly = providers.gradleProperty("coreOnly").orNull == "true"
val desktopOnly = providers.gradleProperty("desktopOnly").orNull == "true"

pluginManagement {
    repositories {
        if (providers.gradleProperty("coreOnly").orNull != "true") google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (providers.gradleProperty("coreOnly").orNull != "true") google()
        mavenCentral()
    }
}
rootProject.name = "typosaurus"
include(":core")
if (desktopOnly) {
    include(":desktop")
} else if (!coreOnly) {
    include(":data", ":app")
}
