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
        versionName = "1.0"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    // Set by the release workflow. Local builds fall back to the debug key.
    val releaseKeystore = System.getenv("KEYSTORE_FILE")
    if (releaseKeystore != null) {
        signingConfigs.create("release") {
            storeFile = file(releaseKeystore)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = System.getenv("KEY_ALIAS")
            keyPassword = storePassword
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(
                if (releaseKeystore != null) "release" else "debug"
            )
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
