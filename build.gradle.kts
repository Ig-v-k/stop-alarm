import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

// Shared conventions, so each module's build file only names its own dependencies.
subprojects {
    plugins.withId("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        }
        dependencies {
            "testImplementation"(kotlin("test"))
        }
    }
    plugins.withId("org.jetbrains.kotlin.android") {
        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    plugins.withId("com.android.library") {
        extensions.configure<com.android.build.gradle.LibraryExtension> {
            compileSdk = 35
            defaultConfig.minSdk = 26
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            lint.abortOnError = false
        }
    }
}

// Every module in modules/ and android-modules/ needs a card in docs/modules/<folder>.md
// (docs/process/MODULE_LIFECYCLE.md). Runs in build-apk.ps1 and CI.
tasks.register("checkDocs") {
    group = "verification"
    description = "Checks that every module has a complete card in docs/modules."
    val cardsDir = file("docs/modules")
    val moduleDirs = subprojects
        .filter { it.path.startsWith(":modules:") || it.path.startsWith(":android-modules:") }
        .map { it.projectDir }
    doLast {
        val requiredSections = listOf("## Проблема", "## Как работает", "## Метрика пользы", "## Приёмка", "## Обслуживание")
        val statuses = setOf("proposal", "experimental", "stable", "deprecated", "rejected")
        val signals = setOf("compare", "count", "predict", "none")
        val moduleIdPattern = Regex("""ModuleId\("([a-z0-9-]+)"\)""")
        val problems = moduleDirs.flatMap { moduleDir ->
            val card = cardsDir.resolve("${moduleDir.name}.md")
            if (!card.isFile) return@flatMap listOf("${moduleDir.name}: missing card ${card.relativeTo(rootDir)}")
            val text = card.readText()
            val moduleIds = moduleDir.resolve("src/main").walkTopDown()
                .filter { it.extension == "kt" }
                .flatMap { source -> moduleIdPattern.findAll(source.readText()).map { it.groupValues[1] } }
                .toList()
            val status = Regex("""^- Статус: (\S+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
            val signal = Regex("""^- Сигнал: (\S+)""", RegexOption.MULTILINE).find(text)?.groupValues?.get(1)
            buildList {
                requiredSections.filterNot { it in text }.forEach { add("${card.name}: no section '$it'") }
                if (status !in statuses) add("${card.name}: status '$status' not in $statuses")
                if (signal !in signals) add("${card.name}: signal '$signal' not in $signals")
                moduleIds.filterNot { "- ModuleId: `$it`" in text }.forEach { add("${card.name}: ModuleId `$it` not named") }
            }
        }
        if (problems.isNotEmpty()) throw GradleException("Module docs incomplete:\n" + problems.joinToString("\n"))
        logger.lifecycle("checkDocs: ${moduleDirs.size} module cards OK")
    }
}
