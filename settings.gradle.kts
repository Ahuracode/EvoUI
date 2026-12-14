pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "EvoUI"

// Pure-Kotlin evolutionary core: no Android dependencies, unit tested on the JVM.
include(":evolution")
// The adaptive Android application (Jetpack Compose).
include(":app")