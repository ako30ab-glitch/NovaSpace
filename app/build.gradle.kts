plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.novaspace"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.novaspace"
        minSdk = 24
        targetSdk = 28
        versionCode = 3
        versionName = "1.1.1-install-fix"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    ndkVersion = "29.0.13846066"

    // Sign debug APKs with both legacy JAR/v1 and modern APK/v2 schemes.
    // This improves compatibility with Android package installers while
    // retaining the same cached debug certificate for in-place upgrades.
    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release { isMinifyEnabled = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":Bcore"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
}
