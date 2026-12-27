plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    packaging {
        // Native libraries stay uncompressed and page aligned inside the APK (needed for 16 KB devices).
        jniLibs { useLegacyPackaging = false }
        resources {
            pickFirsts += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
    namespace = "com.mediaisrael.mistudio"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.mediaisrael.mistudio"
        minSdk = 26; targetSdk = 36; versionCode = 9; versionName = "1.4.3"
    }
    // One signing key for BOTH the website APK and the Google Play bundle. The key comes from the build server
    // (GitHub secrets), never from the project files. Without it the release build is not signed.
    val ksPath = System.getenv("MIMIX_KEYSTORE_FILE")
    signingConfigs {
        if (ksPath != null && file(ksPath).exists()) {
            create("release") {
                storeFile = file(ksPath)
                storePassword = System.getenv("MIMIX_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MIMIX_KEY_ALIAS")
                keyPassword = System.getenv("MIMIX_KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            if (ksPath != null && file(ksPath).exists()) signingConfig = signingConfigs.getByName("release")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
    buildFeatures { compose = true; buildConfig = true }

    // Two editions made from the same code:
    //   business = the public app (login, free 10 minute live sessions, MI MIX PRO payment). This is the one for your website and Google Play.
    //   personal = for your own use only: no login, no limits, nothing locked. Different package name, so both can be installed together.
    flavorDimensions += "edition"
    productFlavors {
        create("business") {
            dimension = "edition"
            buildConfigField("boolean", "BUSINESS", "true")
            manifestPlaceholders["appLabel"] = "MI MIX"
        }
        create("personal") {
            dimension = "edition"
            applicationIdSuffix = ".personal"
            versionNameSuffix = "-personal"
            buildConfigField("boolean", "BUSINESS", "false")
            manifestPlaceholders["appLabel"] = "MI MIX Personal"
        }
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    // Required by WebCam.kt for Bouncy Castle certificate generation
    implementation("org.bouncycastle:bcprov-jdk18on:1.83")
    implementation("org.bouncycastle:bcpkix-jdk18on:1.83")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    // 1.1.1 shipped 4 KB-aligned native code for arm64-v8a and x86_64 and failed Google Play's 16 KB rule. 1.3.10 is 16 KB aligned.
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("com.google.zxing:core:3.5.3")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // CameraX 1.3.4 carried libimage_processing_util_jni.so with 4 KB alignment (fails Google Play's 16 KB rule). 1.4.2 is 16 KB aligned.
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
}
