plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("maven-publish")
}

// Optional Material3 wrapper around :stack-bottom-sheet. The core stays
// raw Compose Foundation; this module only maps MaterialTheme defaults
// (colorScheme, shapes) into SheetConfig.
group = "com.github.pkok1099"
version = "0.1.0"

android {
    namespace = "com.onlasdan.sheetstack.material3"
    compileSdk = 37
    compileSdkMinor = 2
    defaultConfig {
        minSdk = 34
    }
    buildFeatures { compose = true }
    publishing { singleVariant("release") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    api(composeBom)
    api(project(":stack-bottom-sheet"))
    api("androidx.compose.material3:material3")
}

afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.github.pkok1099.stack-bottom-sheet"
                artifactId = "stack-bottom-sheet-material3"
                version = project.version.toString()
            }
        }
    }
}
