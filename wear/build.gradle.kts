// Uhr-App (Wear OS): Tile und Complication. Daten und Befehle laufen über die Handy-App.
plugins {
    id("com.android.application")
}

// Gleiche Version und gleicher Schlüssel wie die Handy-App, eigener versionCode (build.gradle.kts im Hauptordner)
val appVersion = rootProject.extra["appVersion"] as String
val wearVersionCode = rootProject.extra["wearVersionCode"] as Int
val debugVersionCode = rootProject.extra["debugVersionCode"] as Int
val releaseStoreFile = rootProject.extra["releaseStoreFile"] as String
val releaseStorePassword = rootProject.extra["releaseStorePassword"] as String
val releaseKeyAlias = rootProject.extra["releaseKeyAlias"] as String
val releaseKeyPassword = rootProject.extra["releaseKeyPassword"] as String

android {
    namespace = "com.astraconnect.wear"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // Muss der Paket-ID der Handy-App entsprechen – sonst stellt die Data Layer API nichts zu
        applicationId = "io.github.mj1985.blitzlink"
        minSdk = 30 // Wear OS 3
        targetSdk = 36
        // Eigener versionCode (Play Store), siehe build.gradle.kts im Hauptordner
        versionCode = wearVersionCode
        versionName = appVersion
    }

    signingConfigs {
        if (releaseStoreFile.isNotEmpty()) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        // Wie bei der Handy-App, damit Debug-Uhr und Debug-Handy zusammenfinden
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            signingConfig = signingConfigs.findByName("release")
            // R8: ungenutzten Code und Ressourcen entfernen, Code optimieren
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Debug-Builds: fester, hoher versionCode – verhindert „INSTALL_FAILED_VERSION_DOWNGRADE“ beim Neuinstallieren
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.outputs.forEach { it.versionCode.set(debugVersionCode) }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":wear-shared"))
    implementation("androidx.core:core-ktx:1.20.0")

    // Tile
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.protolayout:protolayout:1.4.2")
    implementation("androidx.wear.protolayout:protolayout-material:1.4.2")
    implementation("androidx.concurrent:concurrent-futures:1.3.0")
    // Nur für die Tile-Vorschau im Debug-Build (TilePreviewActivity)
    debugImplementation("androidx.wear.tiles:tiles-renderer:1.6.2")
    // Der Renderer bringt Guava nur zur Laufzeit mit – ohne das fehlt ListenableFuture beim Kompilieren
    debugImplementation("com.google.guava:guava:33.8.0-android")

    // Complication
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0")

    // Verbindung zum Handy
    implementation("com.google.android.gms:play-services-wearable:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")
}
