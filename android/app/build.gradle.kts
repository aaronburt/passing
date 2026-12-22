plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Releases are numbered by the workflow run and signed with the repository's key. Without
// either, as when building yourself, you get version 0.1 and an unsigned release.
val build = System.getenv("VERSION_CODE")?.toInt() ?: 1
val keystore: String? = System.getenv("SIGNING_STORE_FILE")

android {
    namespace = "io.github.aaronburt.passing"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        applicationId = "io.github.aaronburt.passing"
        minSdk = 30
        targetSdk = 36
        versionCode = build
        versionName = "0.$build"
    }
    if (keystore != null) {
        signingConfigs {
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("SIGNING_PASSWORD")
                keyAlias = "passing"
                keyPassword = System.getenv("SIGNING_PASSWORD")
            }
        }
        buildTypes {
            getByName("release") { signingConfig = signingConfigs.getByName("release") }
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.work:work-runtime:2.12.0")
    // Used only by Geofences.kt.
    implementation("com.google.android.gms:play-services-location:21.4.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
