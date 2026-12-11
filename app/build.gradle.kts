plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.moniptv.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.moniptv.app"
        minSdk = 21          // Android 5.0 : couvre les Fire TV Stick et vieilles box
        targetSdk = 35
        versionCode = 48
        versionName = "6.7"

        // VLC : seulement les processeurs des Fire TV et des téléphones (fichier moins lourd)
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    // Signature fixe : les nouvelles versions s'installent par-dessus l'ancienne
    signingConfigs {
        create("moniptv") {
            storeFile = file("moniptv.keystore")
            storePassword = "moniptv"
            keyAlias = "moniptv"
            keyPassword = "moniptv"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("moniptv")
        }
        release {
            signingConfig = signingConfigs.getByName("moniptv")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        jniLibs { useLegacyPackaging = true }
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    val media3 = "1.5.0"

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Réseau (API Xtream, téléchargement M3U)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Lecteur vidéo (HLS + flux .ts/.mp4/.mkv)
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")

    // Lecteur de secours VLC (lit tous les formats : MKV, AC3, DTS, HEVC…)
    implementation("org.videolan.android:libvlc-all:3.6.0")

    // Logos des chaînes / affiches
    implementation("io.coil-kt:coil:2.7.0")
}
