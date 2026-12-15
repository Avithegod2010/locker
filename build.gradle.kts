plugins {
    id("com.android.application") version "9.5.3" apply false
    // AGP 9 has built-in Kotlin support; the standalone kotlin-android plugin conflicts.
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
}
