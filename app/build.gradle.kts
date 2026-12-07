plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Versi dikirim dari GitHub Actions lewat -PappVersionName / -PappVersionCode
val vName: String = (project.findProperty("appVersionName") as String?) ?: "0.0.0-dev"
val vCode: Int = (project.findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1

val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "com.kinecalm.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.kinecalm.app"
        minSdk = 26
        targetSdk = 34
        versionCode = vCode
        versionName = vName
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Tanpa keystore (build lokal) APK release tidak ditandatangani
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
