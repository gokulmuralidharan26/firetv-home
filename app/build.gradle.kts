plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("app.cash.paparazzi")
}

android {
    namespace = "com.clauded.firehome"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.clauded.firehome"
        minSdk = 26          // Fire OS 7 (API 28) and Fire OS 8 (API 30) are both covered
        targetSdk = 30       // Fire OS 8 is Android 11
        versionCode = 15
        versionName = "1.9.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so you can sideload it without setting up a keystore.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    // Sideloaded, not published to Google Play, so the Play target-SDK rule does not apply.
    lint { disable += "ExpiredTargetSdkVersion" }
    packaging { resources { excludes += setOf("META-INF/*.kotlin_module", "META-INF/versions/**") } }
}

dependencies {
    implementation("dev.mobile:dadb:2.0.0")              // talks to the TV's own ADB to press keys & run tune-ups
    implementation("org.nanohttpd:nanohttpd:2.3.1")      // tiny web server for the phone remote
    implementation("com.google.zxing:core:3.5.4")        // QR code on screen so your phone can find the remote
}
