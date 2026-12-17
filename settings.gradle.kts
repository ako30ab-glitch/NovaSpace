pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }

// AGP 8 requires a namespace. Patch the pinned legacy library before Gradle
// configures the included subproject.
val virtualAppBuildFile = file("third_party/VirtualApp/lib/build.gradle")
if (virtualAppBuildFile.isFile) {
    val original = virtualAppBuildFile.readText()
    if (!original.contains("namespace 'com.lody.virtual'")) {
        check(original.contains("android {\\n")) { "VirtualApp android block not found" }
        virtualAppBuildFile.writeText(
            original.replaceFirst("android {\\n", "android {\\n    namespace 'com.lody.virtual'\\n")
        )
    }
}

dependencyResolutionManagement {
    // VirtualApp's library declares its own JitPack/JCenter repositories.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories { google(); mavenCentral(); maven { url = uri("https://jitpack.io") } }
}
rootProject.name = "NovaSpace"
include(":app", ":virtualapp")
project(":virtualapp").projectDir = file("third_party/VirtualApp/lib")
