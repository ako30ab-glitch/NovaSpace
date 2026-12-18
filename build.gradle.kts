import com.android.build.gradle.LibraryExtension

plugins {
    id("com.android.application") version "8.13.2" apply false
    id("com.android.library") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.24" apply false
}

extra["compileSdkVersion"] = 36
extra["minSdk"] = 24

// BlackBox's checked-in module config targets Java 21 and both ARM ABIs.
// NovaSpace standardizes it on the requested JDK 17 / NDK 29 / arm64 build.
subprojects {
    afterEvaluate {
        if (path == ":Bcore") {
            extensions.configure<LibraryExtension>("android") {
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
                defaultConfig {
                    ndk {
                        abiFilters.clear()
                        abiFilters.add("arm64-v8a")
                    }
                }
                ndkVersion = "29.0.13846066"
            }

            // This upstream task downloads bundled Google-services APKs during every
            // preBuild. NovaSpace does not enable GMS payload downloads by default.
            tasks.matching { it.name == "downloadGapps" }.configureEach {
                enabled = false
            }
        }
    }
}
