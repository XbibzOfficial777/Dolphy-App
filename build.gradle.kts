buildscript {
    repositories {
        google()
        mavenCentral()
    }
    dependencies {
        // AGP 8.10 bundles an R8 that predates Kotlin 2.3 metadata, which makes every minified
        // build warn "An error occurred when parsing kotlin metadata". Per
        // developer.android.com/studio/build/kotlin-d8-r8-versions, R8 8.13.19 is the release
        // that understands Kotlin 2.2/2.3 for AGP 8.2.2-8.13, so pin it ahead of the bundled copy.
        // Drop this block once AGP itself moves past 8.13.
        classpath("com.android.tools:r8:8.13.19")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.chaquopy) apply false
}
