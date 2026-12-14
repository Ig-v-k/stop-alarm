plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    implementation(project(":core"))
    testImplementation(testFixtures(project(":core")))
    // Tests only: checks the module together with the real timer and weekly schedule. Production code never depends on them.
    testImplementation(project(":modules:timer"))
    testImplementation(project(":modules:schedule-weekly"))
}
