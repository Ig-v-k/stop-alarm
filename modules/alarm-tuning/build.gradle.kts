plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(project(":core"))
    testImplementation(testFixtures(project(":core")))
    // Tests only: checks the module together with real modules. Production code never depends on them.
    testImplementation(project(":modules:timer"))
    testImplementation(project(":modules:profiles-manual"))
    testImplementation(project(":modules:schedule-weekly"))
}
