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

rootProject.name = "stop-alarm"

// Kernel: contracts, module registry, event bus, settings. Pure Kotlin.
include(":core")

// Feature modules in pure Kotlin. Each depends only on :core.
include(
    ":modules:timer",
    ":modules:profiles-manual",
    ":modules:launcher-manual",
    ":modules:debug-time-warp",
)

// Android-only modules (system alarm, sound, vibration). Each depends only on :core.
include(
    ":android-modules:platform",
    ":android-modules:notify-sound",
    ":android-modules:notify-vibration",
)

// Composition root: picks the modules and draws the UI.
include(":app-android")
