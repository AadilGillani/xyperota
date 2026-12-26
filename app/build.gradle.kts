plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.aadil.novaupdater"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aadil.turboenhancer"
        minSdk = 28
        targetSdk = 35
        versionCode = 11
        versionName = "0.6.3"
    }

    signingConfigs {
        // Fixed test key so each GitHub test build can update the previous one.
        // Public test key only: never use it for a real release.
        getByName("debug") {
            storeFile = file("debug-test.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            // Sign both ways: some installers and file managers still check the older v1 signature.
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        // GitHub edition: full app inventory and the verified installer.
        create("full") {
            dimension = "edition"
            applicationIdSuffix = ".full"
            buildConfigField("boolean", "INSTALL_ENABLED", "true")
        }
        // Play edition: no QUERY_ALL_PACKAGES, no REQUEST_INSTALL_PACKAGES, no installing.
        create("play") {
            dimension = "edition"
            versionNameSuffix = "-play"
            buildConfigField("boolean", "INSTALL_ENABLED", "false")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        resources.excludes += "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        resources.excludes += "META-INF/DEPENDENCIES"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // Shizuku is only in the GitHub (full) edition, for the debloater and dialer switch.
    "fullImplementation"("dev.rikka.shizuku:api:13.1.5")
    "fullImplementation"("dev.rikka.shizuku:provider:13.1.5")
    "fullImplementation"("com.github.MuntashirAkon:libadb-android:3.1.1")
    "fullImplementation"("org.conscrypt:conscrypt-android:2.5.3")
    "fullImplementation"("org.bouncycastle:bcpkix-jdk15to18:1.81")
    testImplementation("junit:junit:4.13.2")
}
