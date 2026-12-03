buildscript {
    dependencies {
        // Android Gradle Plugin 9 compiles Kotlin itself (built-in Kotlin) with the Kotlin Gradle
        // plugin found here; without this line it would use the older one it was built against.
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.5.0")
    }
}

plugins {
    id("com.android.application") version "9.5.3" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.5.0" apply false
}
