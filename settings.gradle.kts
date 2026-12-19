// stack-bottom-sheet: stackable bottom sheets for Jetpack Compose.
//
// Two artifacts:
//   :stack-bottom-sheet            core, raw Compose Foundation only
//   :stack-bottom-sheet-material3  optional Material3 defaults wrapper
pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
    resolutionStrategy {
        eachPlugin {
            when (requested.id.id) {
                "com.android.library" -> useVersion("9.5.3")
                "org.jetbrains.kotlin.plugin.compose" -> useVersion("2.4.21")
                "dev.detekt" -> useVersion("2.0.0-alpha.7")
                "org.jlleitschuh.gradle.ktlint" -> useVersion("15.0.1")
                "app.cash.paparazzi" -> useVersion("2.0.0-alpha05.1")
            }
        }
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "stack-bottom-sheet"
include(":stack-bottom-sheet", ":stack-bottom-sheet-material3")
