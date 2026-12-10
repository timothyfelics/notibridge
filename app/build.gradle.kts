plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.notibridge"
    compileSdk = 34

    defaultConfig {
        applicationId = "app.notibridge"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "0.4.0"
        resourceConfigurations += "en"
    }

    // The permanent signing key is NOT stored in the repository. CI restores it from the
    // KEYSTORE_BASE64 secret into dev.keystore. Without it (forks, local builds) the
    // standard debug key is used so anyone can still build the app.
    val devKeystore = rootProject.file("dev.keystore")
    signingConfigs {
        create("dev") {
            storeFile = devKeystore
            storePassword = "notibridge"
            keyAlias = "notibridge"
            keyPassword = "notibridge"
        }
    }
    val signing = if (devKeystore.exists()) signingConfigs.getByName("dev") else signingConfigs.getByName("debug")

    buildTypes {
        debug {
            signingConfig = signing
        }
        release {
            signingConfig = signing
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "/META-INF/*.version",
                "/META-INF/com/android/build/gradle/app-metadata.properties",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "/kotlin/**",
            )
        }
    }
    lint { checkReleaseBuilds = false }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
