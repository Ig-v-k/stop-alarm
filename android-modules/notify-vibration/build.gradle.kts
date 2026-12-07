plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "stopalarm.android.notifyvibration"
}

dependencies {
    implementation(project(":core"))
}
