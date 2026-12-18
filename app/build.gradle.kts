plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.novaspace"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.novaspace"
        // Android 13+; POCO X7 ships with Android 14.
        minSdk = 33
        // Keep the host app target at Android 14 for the first compatibility pass.
        targetSdk = 34
        versionCode = 4
        versionName = "1.1.2-android13-plus"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    ndkVersion = "29.0.13846066"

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
