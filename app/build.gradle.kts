plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// Numéro de version : fourni par GitHub Actions (numéro du build), 1 en local.
val codeVersion = (findProperty("versionCode") as String?)?.toIntOrNull() ?: 1

// Clé de signature : fournie par GitHub Actions (secrets du dépôt).
val cheminCle: String? = System.getenv("FRACTIO_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }

android {
    namespace = "fr.fractio"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.fractio"
        minSdk = 29
        targetSdk = 35
        versionCode = codeVersion
        versionName = "1.0.$codeVersion"
        resourceConfigurations += listOf("fr")
        buildConfigField("String", "DEPOT_GITHUB", "\"thomasjousse/fractio\"")
        // Jeton GitHub en lecture seule, facultatif, intégré au build pour les mises à jour.
        // Sinon il se saisit dans Réglages.
        buildConfigField("String", "JETON_GITHUB", "\"${System.getenv("FRACTIO_JETON_MAJ") ?: ""}\"")
        // Clé gratuite OpenRouteService facultative (sinon routage piéton OSM sans clé).
        buildConfigField("String", "CLE_ORS", "\"${System.getenv("FRACTIO_CLE_ORS") ?: ""}\"")
    }

    signingConfigs {
        if (cheminCle != null) {
            create("release") {
                storeFile = file(cheminCle)
                storePassword = System.getenv("FRACTIO_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("FRACTIO_KEY_ALIAS")
                keyPassword = System.getenv("FRACTIO_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (cheminCle != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            // Miroir Google de Maven Central : Maven Central limite les accès depuis GitHub Actions.
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = false
            }
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.test.ext:junit-ktx:1.2.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
