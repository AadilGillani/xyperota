import java.security.KeyStore
import java.security.MessageDigest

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

// Both editions use the same monotonic update code. CI passes the result of its phone check.
val updateCode = providers.gradleProperty("xyVersionCode").orElse("18").get().toInt()
require(updateCode in 18..2_100_000_000) { "Invalid XyperOTA update code" }

// Opt in locally only. CI builds unsigned and signs on a different, protected runner.
val localSigning = providers.gradleProperty("xyReleaseSigning").orElse("false").get().toBooleanStrict()
val alphaPreview = providers.gradleProperty("xyAlphaPreview").orElse("false").get().toBooleanStrict()
val debugSandbox = providers.gradleProperty("xyDebugSandbox").orElse("false").get().toBooleanStrict()
require(!debugSandbox || (alphaPreview && !localSigning)) { "Sandbox requires unsigned alpha configuration and the dedicated debug test key" }
// A preview can exercise packaging but cannot use the private release key.
require(!alphaPreview || !localSigning) { "Alpha packaging requires unsigned review" }
fun signingInput(name: String) = providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
    ?: throw GradleException("Missing signing input: $name")

android {
    namespace = "com.aadil.novaupdater"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aadil.turboenhancer"
        minSdk = 28
        targetSdk = 35
        versionCode = updateCode
        versionName = if (alphaPreview) "2.0.0-alpha.10" else "1.5.0-test.3"
        manifestPlaceholders["xyAppLabel"] = "@string/app_name"
        buildConfigField("boolean", "DEBUG_SANDBOX", "false")

        buildConfigField("String", "COMMUNITY_URL", "\"${communityProp("url")}\"")
        buildConfigField("String", "COMMUNITY_KEY", "\"${communityProp("key")}\"")
        buildConfigField("String", "COMMUNITY_GOOGLE_CLIENT_ID", "\"${communityProp("googleClientId")}\"")
        buildConfigField("boolean", "COMMUNITY_EMAIL", communityProp("email", "false"))
        buildConfigField("boolean", "COMMUNITY_PHONE", communityProp("phone", "false"))
        buildConfigField("boolean", "COMMUNITY_APPLE", communityProp("apple", "false"))
        buildConfigField("boolean", "COMMUNITY_ANONYMOUS", communityProp("anonymous", "false"))
    }

    signingConfigs {
        if (localSigning) {
            // The local keystore file must remain outside the repository.
            val path = file(signingInput("XY_KEYSTORE_PATH")).canonicalFile
            require(path.isFile && !path.toPath().startsWith(rootDir.canonicalFile.toPath())) {
                "Use a keystore outside this checkout"
            }
            val storePass = signingInput("RELEASE_KEYSTORE_PASSWORD")
            val aliasName = signingInput("RELEASE_KEY_ALIAS")
            val entryPass = signingInput("RELEASE_KEY_PASSWORD")
            val baselines = listOf("XY_FULL_BASELINE", "XY_PLAY_BASELINE")
                .map { signingInput(it).trim().lowercase() }.filter { it != "absent" }
            require(baselines.isNotEmpty() && baselines.all { it.matches(Regex("[1-9][0-9]{0,9}:[0-9a-f]{64}")) }) {
                "Check both installed baselines before signing"
            }
            val keyStore = KeyStore.getInstance(path, storePass.toCharArray())
            require(keyStore.isKeyEntry(aliasName)) { "Expected a signing key entry" }
            val digest = MessageDigest.getInstance("SHA-256").digest(keyStore.getCertificate(aliasName).encoded)
                .joinToString("") { "%02x".format(it) }
            require(digest != "18aced967bf88af2eb33cbb873a22913598d4de15543271bcf4dc829e6f3468f" &&
                baselines.all { it.substringAfter(':') == digest && it.substringBefore(':').toLong() < updateCode }) {
                "The release signer or update code does not match the phone"
            }
            create("release") {
                storeFile = path
                storePassword = storePass
                keyAlias = aliasName
                keyPassword = entryPass
                enableV2Signing = true
                enableV3Signing = true
            }
        }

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
            if (debugSandbox) manifestPlaceholders["xyAppLabel"] = "XyperOTA Full DEBUG"
            buildConfigField("boolean", "INSTALL_ENABLED", "true")
        }
        // Play edition: no QUERY_ALL_PACKAGES, no REQUEST_INSTALL_PACKAGES, no installing.
        create("play") {
            dimension = "edition"
            versionNameSuffix = "-play"
            if (debugSandbox) manifestPlaceholders["xyAppLabel"] = "XyperOTA Play DEBUG"
            buildConfigField("boolean", "INSTALL_ENABLED", "false")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
            if (debugSandbox) {
                applicationIdSuffix = ".debug"
                versionNameSuffix = "-debug"
                buildConfigField("boolean", "DEBUG_SANDBOX", "true")
            }
        }
        release {
            if (localSigning) signingConfig = signingConfigs.getByName("release")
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

// A sandbox must never emit a release package, even unsigned.
androidComponents {
    beforeVariants(selector().withBuildType("release")) {
        if (debugSandbox) it.enable = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("com.google.zxing:core:3.5.4")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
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
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}
