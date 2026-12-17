plugins {
    id("com.android.library")
    id("maven-publish")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")
}

// Coordinates for composite-build dependency substitution and for
// JitPack, which builds the release publication from a git tag.
group = "com.onlasdan"
version = "0.1.0"

android {
    namespace = "com.onlasdan.sheetstack"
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
    // Raw Compose Foundation only; no Material3, no design-system tokens.
    // api: public signatures expose Modifier/Color/Shape/ColumnScope.
    api("androidx.compose.ui:ui")
    api("androidx.compose.ui:ui-graphics")
    api("androidx.compose.foundation:foundation")
    // BackHandler for SheetStackHost; not exposed in public signatures.
    implementation("androidx.activity:activity-compose:1.13.0")
    testImplementation("junit:junit:4.13.2")
}

// Release publication so JitPack (and any Maven repository) can build
// and serve the AAR from a tag. Nothing is published from here directly.
afterEvaluate {
    publishing {
        publications {
            create<MavenPublication>("release") {
                from(components["release"])
                groupId = "com.github.pkok1099.stack-bottom-sheet"
                artifactId = "stack-bottom-sheet"
                version = project.version.toString()
            }
        }
    }
}
