plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Every commit raises the version, so a new APK always installs over the old one.
val commitCount: Int = providers.exec {
    commandLine("git", "rev-list", "--count", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.get().trim().toIntOrNull() ?: 1

android {
    namespace = "app.stopalarm"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.stopalarm"
        minSdk = 26
        targetSdk = 35
        versionCode = commitCount
        versionName = "0.1.$commitCount"
    }

    // The project's own key, kept in the repository: APKs from this PC and from GitHub
    // are signed the same way and install over each other. Not a Google Play key.
    signingConfigs {
        create("project") {
            storeFile = rootProject.file("signing/stop-alarm.jks")
            storePassword = "stop-alarm"
            keyAlias = "stop-alarm"
            keyPassword = "stop-alarm"
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("project")
        }
        getByName("debug") {
            signingConfig = signingConfigs.getByName("project")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":modules:timer"))
    implementation(project(":modules:profiles-manual"))
    implementation(project(":modules:launcher-manual"))
    implementation(project(":modules:debug-time-warp"))
    implementation(project(":modules:schedule-weekly"))
    implementation(project(":modules:schedule-learned"))
    implementation(project(":modules:reminder-upcoming"))
    implementation(project(":modules:reminder-late-start"))
    implementation(project(":modules:schedule-suggest"))
    implementation(project(":modules:alarm-tuning"))
    implementation(project(":modules:departure-actual"))
    implementation(project(":android-modules:platform"))
    implementation(project(":android-modules:notify-sound"))
    implementation(project(":android-modules:notify-vibration"))
    implementation(project(":android-modules:notify-reminder"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
}
