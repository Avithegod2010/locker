plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has built-in Kotlin support; the standalone kotlin-android plugin conflicts.
    // Compose plugin 2.5.0 aligns the built-in Kotlin Gradle plugin to 2.5.0.
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
