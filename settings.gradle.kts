pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
        maven(url = "https://www.jitpack.io")
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven(url = "https://www.jitpack.io")
    }
}

rootProject.name = "NovaSpace"

include(":app")
include(":Bcore", ":black-reflection", ":compiler")

project(":Bcore").projectDir = file("third_party/blackbox/Bcore")
project(":black-reflection").projectDir = file("third_party/blackbox/black-reflection")
project(":compiler").projectDir = file("third_party/blackbox/compiler")
