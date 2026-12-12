plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.detekt)
}

// Syntax-only Detekt (no type resolution); 1.23.8 is outside its published
// Kotlin/Gradle/AGP matrix. See docs/RELEASE.md.
detekt {
    buildUponDefaultConfig = true
    config.setFrom(files("config/detekt/detekt.yml"))
    baseline = file("config/detekt/detekt-baseline.xml")
    source.setFrom(files("core/src", "app/src"))
}
