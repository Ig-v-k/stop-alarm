plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(project(":core"))
    testImplementation(testFixtures(project(":core")))
    // Tests only: checks the module together with the real timer. Production code never depends on it.
    testImplementation(project(":modules:timer"))
}
