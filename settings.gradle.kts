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
    ":modules:schedule-weekly",
    ":modules:schedule-learned",
    ":modules:reminder-upcoming",
    ":modules:reminder-late-start",
    ":modules:schedule-suggest",
    ":modules:alarm-tuning",
    ":modules:departure-actual",
)

// Android-only modules (system alarm, sound, vibration). Each depends only on :core.
include(
    ":android-modules:platform",
    ":android-modules:notify-sound",
    ":android-modules:notify-vibration",
    ":android-modules:notify-reminder",
)

// Composition root: picks the modules and draws the UI.
include(":app-android")
