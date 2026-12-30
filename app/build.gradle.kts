plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.farid.pippip"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("PIP_PIP_VERSION_CODE")?.toIntOrNull()) ?: 4
        versionName = System.getenv("PIP_PIP_VERSION_NAME")?.takeIf { it.isNotBlank() } ?: "1.0.3"

        ndk {
            abiFilters += "arm64-v8a"
        }

        // Server-side proxy endpoint injected only at build time from CI/env.
        // No Gemini, Groq, or OpenRouter API keys are ever stored in the APK.
        val agentServerUrl = (System.getenv("AGENT_SERVER_URL") ?: "")
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
        buildConfigField("String", "AGENT_SERVER_URL", "\"$agentServerUrl\"")

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    androidResources {
        localeFilters += listOf("en", "bn")
    }

    signingConfigs {
        create("debugConfig") {
            storeFile = file("${rootDir}/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        val ciKeystorePath = System.getenv("PIP_PIP_KEYSTORE_PATH")
        if (!ciKeystorePath.isNullOrBlank() && file(ciKeystorePath).exists()) {
            create("releasePinned") {
                storeFile = file(ciKeystorePath)
                storePassword = System.getenv("PIP_PIP_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("PIP_PIP_KEY_ALIAS") ?: ""
                keyPassword = System.getenv("PIP_PIP_KEY_PASSWORD") ?: ""
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("releasePinned")
                ?: signingConfigs.getByName("debugConfig")
        }
        debug {
            signingConfig = signingConfigs.getByName("debugConfig")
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

    packaging {
        jniLibs {
            // Compress large GeckoView native libs (e.g. libxul.so) inside the APK for a much smaller download
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.mozilla.geckoview.arm64)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
