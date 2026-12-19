// Declares shared plugin classloaders once at the root so subprojects do not
// load the Kotlin Gradle plugin multiple times.
plugins {
    id("com.android.library") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
    id("app.cash.paparazzi") apply false
}
