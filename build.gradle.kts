// Les versions des plugins sont fixées dans settings.gradle.kts (pluginManagement).
// Chargés au niveau racine pour partager un seul classloader Kotlin/Android entre :core et :app.
plugins {
    id("com.android.application") apply false
    id("org.jetbrains.kotlin.android") apply false
    id("org.jetbrains.kotlin.jvm") apply false
    id("org.jetbrains.kotlin.plugin.compose") apply false
    id("org.jetbrains.kotlin.plugin.serialization") apply false
    id("com.google.devtools.ksp") apply false
    id("io.gitlab.arturbosch.detekt") apply false
}
