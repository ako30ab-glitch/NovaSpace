pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    // VirtualApp's legacy dependencies are mirrored outside Maven Central.
    // Keep all repositories centralized so CI resolves the same coordinates
    // consistently instead of silently ignoring the mirrors.
    repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        maven { url = uri("https://maven.aliyun.com/repository/jcenter") }
        maven { url = uri("https://maven.aliyun.com/nexus/content/groups/public") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://developer.huawei.com/repo/") }
    }
}

rootProject.name = "NovaSpace"
include(":app", ":virtualapp")
project(":virtualapp").projectDir = file("third_party/VirtualApp/lib")
