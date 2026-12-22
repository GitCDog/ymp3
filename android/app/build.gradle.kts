plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ymp3.downloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ymp3.downloader"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "3.0"
    }

    // stored uncompressed, so the app can compare the size of its copy
    androidResources {
        noCompress += "traineddata"
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources.excludes.add("META-INF/*")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

dependencies {
    // NewPipeExtractor uses Java APIs that older Android versions lack
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:2.0.4")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")
    implementation("androidx.documentfile:documentfile:1.0.1")

    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // YouTube extraction (same library used by the NewPipe app)
    implementation("com.github.teamnewpipe:NewPipeExtractor:v0.27.1")

    // Audio transcoding to MP3. The original com.arthenica:ffmpeg-kit-*
    // artifacts were pulled from Maven Central after the project's 2025
    // retirement. This is a community rebuild of the same FFmpegKit codebase
    // (same com.arthenica.ffmpegkit Java API, verified to contain real
    // native libraries built with libmp3lame support, updated for Android's
    // 16 KB page size requirement).
    implementation("com.moizhassan.ffmpeg:ffmpeg-kit-16kb:6.1.1")

    // On-device text recognition for song lists in screenshots (no server, no network)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // ML Kit has no Cyrillic model, Tesseract reads the Russian titles
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.7.0")
}
