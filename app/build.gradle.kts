// Communities backend settings. They are public values (the Supabase project address, its publishable
// "anon" key and the Google sign-in Web client ID); access is controlled by the database's own rules.
// Fill them in gradle.properties (see docs/COMMUNITIES_SETUP.md). Never put a secret or service_role key here.
fun communityProp(name: String, default: String = ""): String =
    (project.findProperty("community.$name") as String?)?.trim()
        ?: System.getenv("COMMUNITY_" + name.uppercase())?.trim()
        ?: default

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
        versionCode = 17
        versionName = "1.5.0-test.2"

        buildConfigField("String", "COMMUNITY_URL", "\"${communityProp("url")}\"")
        buildConfigField("String", "COMMUNITY_KEY", "\"${communityProp("key")}\"")
        buildConfigField("String", "COMMUNITY_GOOGLE_CLIENT_ID", "\"${communityProp("googleClientId")}\"")
        buildConfigField("boolean", "COMMUNITY_EMAIL", communityProp("email", "false"))
        buildConfigField("boolean", "COMMUNITY_PHONE", communityProp("phone", "false"))
        buildConfigField("boolean", "COMMUNITY_APPLE", communityProp("apple", "false"))
        buildConfigField("boolean", "COMMUNITY_ANONYMOUS", communityProp("anonymous", "false"))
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
    // Communities: Google sign-in through Android's Credential Manager.
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    // Shizuku is only in the GitHub (full) edition, for the debloater and dialer switch.
    "fullImplementation"("dev.rikka.shizuku:api:13.1.5")
    "fullImplementation"("dev.rikka.shizuku:provider:13.1.5")
    "fullImplementation"("com.github.MuntashirAkon:libadb-android:3.1.1")
    "fullImplementation"("org.conscrypt:conscrypt-android:2.5.3")
    "fullImplementation"("org.bouncycastle:bcpkix-jdk15to18:1.81")
    testImplementation("junit:junit:4.13.2")
}
