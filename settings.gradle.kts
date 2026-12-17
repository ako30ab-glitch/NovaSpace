pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }

dependencyResolutionManagement {
    // VirtualApp's library declares its own JitPack/JCenter repositories.
    repositoriesMode.set(RepositoriesMode.PREFER_PROJECT)
    repositories { google(); mavenCentral(); maven { url = uri("https://jitpack.io") } }
}
rootProject.name = "NovaSpace"
include(":app", ":virtualapp")
project(":virtualapp").projectDir = file("third_party/VirtualApp/lib")
