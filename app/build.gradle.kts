plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val receiverAppId: String = (project.findProperty("castpic.receiverAppId") as String?) ?: "CC1AD845"

android {
    namespace = "com.castpic"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.benostein.castpic"
        // 28 for ImageDecoder (handles EXIF rotation and HEIC for us)
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "CAST_APP_ID", "\"$receiverAppId\"")
    }

    // Upload key for Play. Paths and passwords come from env vars so nothing
    // secret lives in the repo. Without them, release builds are unsigned.
    val keystorePath = System.getenv("CASTPIC_KEYSTORE")
    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("CASTPIC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CASTPIC_KEY_ALIAS") ?: "upload"
                keyPassword = System.getenv("CASTPIC_KEY_PASSWORD")
                    ?: System.getenv("CASTPIC_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.2")

    implementation("com.google.android.gms:play-services-cast-framework:22.1.0")
    implementation("androidx.mediarouter:mediarouter:1.8.1")

    implementation("io.coil-kt.coil3:coil-compose:3.3.0")
    implementation("io.coil-kt.coil3:coil-video:3.3.0")
    implementation("me.saket.telephoto:zoomable-image-coil3:0.17.0")
    implementation("me.saket.telephoto:flick:0.17.0")

    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-ui-compose:1.8.0")
    implementation("androidx.media3:media3-transformer:1.8.0")
    implementation("androidx.media3:media3-effect:1.8.0")

    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("androidx.exifinterface:exifinterface:1.4.1")

    testImplementation("junit:junit:4.13.2")
}
