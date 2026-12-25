plugins {
    id("com.android.application")
}

android {
    namespace = "com.orel6505.notificationlimitexpander"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.orel6505.notificationlimitexpander"
        minSdk = 30
        targetSdk = 37
        versionCode = 2
        versionName = "1.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Personal builds only: replace with your own key before distributing.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Provided at runtime by the framework (Vector / LSPosed); must not be bundled.
    compileOnly("io.github.libxposed:api:102.0.0")
    // Finds obfuscated WhatsApp methods at runtime.
    implementation("org.luckypray:dexkit:2.3.1")
}
