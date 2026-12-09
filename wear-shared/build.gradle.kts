// Gemeinsames Datenformat von Handy- und Uhr-App (Wear OS)
plugins {
    id("com.android.library")
}

android {
    namespace = "com.astraconnect.shared"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 26
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // Echte org.json-Implementierung für Unit-Tests (Android-Stub liefert nur Defaultwerte)
    testImplementation("org.json:json:20260814")
}
