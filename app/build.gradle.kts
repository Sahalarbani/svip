plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.arbdevai.svip"
    // Compose 1.13 (BOM 2026.12.00) mensyaratkan compileSdk 37.1.
    // targetSdk tetap 36 untuk menghindari behavior change Android 17.
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.arbdevai.svip"
        minSdk = 29
        targetSdk = 36
        versionCode = 10103
        versionName = "1.1.3"
    }

    flavorDimensions += "engine"
    productFlavors {
        create("lite") {
            dimension = "engine"
            // WebView universal: tanpa native lib, satu APK semua ABI.
            buildConfigField(
                "String", "UPDATE_ASSET_PREFIX", "\"SVIP-Lite-\""
            )
        }
        create("gecko64") {
            dimension = "engine"
            applicationIdSuffix = ".gecko"
            versionCode = 10200
            versionName = "1.2.0"
            ndk { abiFilters += "arm64-v8a" }
            buildConfigField(
                "String", "UPDATE_ASSET_PREFIX", "\"SVIP-Gecko-\""
            )
        }
        create("gecko32") {
            dimension = "engine"
            applicationIdSuffix = ".gecko"
            versionCode = 10200
            versionName = "1.2.0"
            ndk { abiFilters += "armeabi-v7a" }
            buildConfigField(
                "String", "UPDATE_ASSET_PREFIX", "\"SVIP-Gecko-\""
            )
        }
    }
    // Source Gecko dipakai bersama flavor gecko64/gecko32; bedanya
    // hanya artifact GeckoView per ABI, bukan fat APK dua ABI.
    sourceSets {
        getByName("gecko64") {
            java.setSrcDirs(
                listOf("src/gecko64/java", "src/gecko/java")
            )
            res.setSrcDirs(
                listOf("src/gecko64/res", "src/gecko/res")
            )
            assets.setSrcDirs(
                listOf("src/gecko64/assets", "src/gecko/assets")
            )
        }
        getByName("gecko32") {
            java.setSrcDirs(
                listOf("src/gecko32/java", "src/gecko/java")
            )
            res.setSrcDirs(
                listOf("src/gecko32/res", "src/gecko/res")
            )
            assets.setSrcDirs(
                listOf("src/gecko32/assets", "src/gecko/assets")
            )
        }
    }

    lint {
        abortOnError = false
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("RELEASE_KEYSTORE") ?: "release.keystore"
            val keystoreFile = file(keystorePath)
            if (keystoreFile.exists()) {
                storeFile = keystoreFile
                storePassword = System.getenv("KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("KEY_ALIAS") ?: "svip-release"
                keyPassword = System.getenv("KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val releaseKeystore = System.getenv("RELEASE_KEYSTORE") ?: "release.keystore"
            if (file(releaseKeystore).exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            applicationIdSuffix = ".debug"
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
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.okhttp)
    implementation(libs.androidx.webkit)
    implementation(libs.androidx.media)
    // GeckoView 162.0.20261218144139: versi terbaru terverifikasi di
    // maven.mozilla.org 2026-12-23 (arm64 AAR 94.011.155 byte,
    // armeabi-v7a AAR 91.037.705 byte).
    "gecko64Implementation"(
        "org.mozilla.geckoview:geckoview-arm64-v8a:162.0.20261218144139"
    )
    "gecko32Implementation"(
        "org.mozilla.geckoview:geckoview-armeabi-v7a:162.0.20261218144139"
    )
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
