// Declares shared plugin classloaders once at the root so subprojects do not
// load the Kotlin Gradle plugin multiple times.
plugins {
    id("com.android.library") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
    id("dev.detekt") apply false
    id("org.jlleitschuh.gradle.ktlint") apply false
    id("app.cash.paparazzi") apply false
}

subprojects {
    plugins.withId("dev.detekt") {
        extensions.configure<dev.detekt.gradle.extensions.DetektExtension>("detekt") {
            buildUponDefaultConfig.set(true)
            config.setFrom(rootProject.files("config/detekt/detekt.yml"))
        }
    }
}
