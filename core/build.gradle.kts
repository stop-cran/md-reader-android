plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.commonmark)
    implementation(libs.commonmark.tables)
    implementation(libs.commonmark.strikethrough)
    implementation(libs.commonmark.autolink)
    implementation(libs.commonmark.task.list)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

val verifyJvmBoundary = tasks.register("verifyJvmBoundary") {
    group = "verification"
    description = "Rejects Android dependencies and imports in the pure JVM core."
    doLast {
        listOf("compileClasspath", "runtimeClasspath", "testRuntimeClasspath").forEach { name ->
            configurations.getByName(name).incoming.resolutionResult.allComponents.forEach component@{ component ->
                val module = component.moduleVersion ?: return@component
                check(
                    !module.group.startsWith("android.") &&
                        !module.group.startsWith("androidx.") &&
                        !module.group.startsWith("com.android") &&
                        !module.group.startsWith("com.google.android") &&
                        module.group != "org.robolectric",
                ) { "Android dependency in :core $name: $module" }
            }
        }
        fileTree("src") { include("**/*.kt", "**/*.java") }.forEach { source ->
            check(!Regex("""(?m)^\s*import\s+(android|androidx)\.""").containsMatchIn(source.readText())) {
                "Android import in :core: $source"
            }
        }
    }
}

tasks.check {
    dependsOn(verifyJvmBoundary)
}
