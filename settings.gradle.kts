pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.9.1"
        id("org.jetbrains.kotlin.android") version "2.1.0"
        id("org.jetbrains.kotlin.jvm") version "2.1.0"
        id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
        id("org.jetbrains.kotlin.plugin.serialization") version "2.1.0"
        id("com.google.devtools.ksp") version "2.1.0-1.0.29"
        id("io.gitlab.arturbosch.detekt") version "1.23.8"
    }
}

val sansAndroid = System.getenv("FRACTIO_SANS_ANDROID") != null

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (sansAndroid) {
            maven("https://repo1.maven.org/maven2/")
        } else {
            google()
            mavenCentral()
        }
    }
}

rootProject.name = "Fractio"

// Le moteur de séance (pur Kotlin, sans Android) se teste seul :
//   FRACTIO_SANS_ANDROID=1 ./gradlew :core:test
include(":core")
if (!sansAndroid) {
    include(":app")
}
