import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Names the APK wake-word-debug.apk instead of the generic app-debug.apk.
base {
    archivesName.set("wake-word")
}

// Shared with the watch app. Empty means the watch is not answered.
val watchKey: String = localProperties.getProperty("watch.key", "").trim()

android {
    namespace = "app.wakeword"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "app.wakeword"
        minSdk = 26
        targetSdk = 37
        versionCode = 9
        versionName = "1.8"
        buildConfigField("String", "WATCH_KEY", "\"$watchKey\"")
        // Phones only; keeps the native libraries from quadrupling the APK.
        ndk { abiFilters += "arm64-v8a" }
    }

    // The sherpa library carries its own ONNX Runtime for ABIs we do not ship.
    packaging {
        jniLibs.excludes += listOf("lib/x86/**", "lib/x86_64/**", "lib/armeabi-v7a/**")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-service:2.11.1")
    implementation("androidx.datastore:datastore-preferences:1.3.0")

    implementation("com.garmin.connectiq:ciq-companion-app-sdk:2.4.0@aar")
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
    // Statically linked, so it does not clash with the ONNX Runtime above.
    implementation("com.k2fsa.sherpa:sherpa-onnx-static-link-onnxruntime:2.0.4@aar")

    testImplementation("junit:junit:4.13.2")
    // Same ai.onnxruntime API for the desktop JVM, so the detector can be tested without a phone.
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.32.0")
}
