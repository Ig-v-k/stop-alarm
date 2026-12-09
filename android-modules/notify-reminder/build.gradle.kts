plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "stopalarm.android.notifyreminder"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
}
