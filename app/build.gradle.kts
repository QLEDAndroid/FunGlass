plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.funglass.xposed"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.funglass.xposed"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0-alpha"
    }

    // Stable debug signing key committed to the repo so every CI build produces an APK
    // signed with the same certificate, allowing adb install -r to upgrade in place.
    // This is a DEBUG-ONLY keystore and must never be used for release artifacts.
    signingConfigs {
        create("funGlassDebug") {
            storeFile = rootProject.file("keystore/funglass-debug.jks")
            storePassword = "funglass"
            keyAlias = "funglass"
            keyPassword = "funglass"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("funGlassDebug")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
}
