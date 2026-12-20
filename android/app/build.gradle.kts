plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// iTeam Next builds get Firebase push (the CI writes google-services.json for them only).
if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

android {
    namespace = "com.jondhale.iteam"
    compileSdk = 36
    defaultConfig {
        // ITEAM_RELAY=1 builds "iTeam Next": a separate app (installs beside iTeam) that uses our relay server.
        val relay = System.getenv("ITEAM_RELAY") == "1"
        applicationId = if (relay) "com.jondhale.iteam.next" else "com.jondhale.iteam"
        manifestPlaceholders["appLabel"] = if (relay) "iTeam Next" else "iTeam Chat"
        buildConfigField("boolean", "RELAY", relay.toString())
        // ITEAM_PLAY=1: the Google Play build — updates come from Play, never from the website APK.
        buildConfigField("boolean", "PLAY", (System.getenv("ITEAM_PLAY") == "1").toString())
        buildConfigField("String", "RELAY_URL", "\"" + (System.getenv("RELAY_URL") ?: "https://relay.iteamchat.in") + "\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"" + (System.getenv("GOOGLE_WEB_CLIENT_ID")?.takeIf { it.isNotEmpty() } ?: "603856666333-7inq30o6ldtb0ajp0mvuul53ifel8f3i.apps.googleusercontent.com") + "\"")
        minSdk = 28
        targetSdk = 36
        // Phones only (ARM). Leaving out the x86 emulator libraries keeps the website APK under GitHub's 100 MB file limit.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        // One rising number for every build (sideload APK and Play bundle): minutes since 1 Jan 2025.
        versionCode = (System.getenv("VERSION_CODE") ?: System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = System.getenv("VERSION_NAME") ?: ("1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0"))
        // CloudKit web API token (public by design, like any CloudKit JS page) and environment.
        buildConfigField("String", "CK_TOKEN", "\"" + (System.getenv("CK_API_TOKEN") ?: "") + "\"")
        buildConfigField("String", "CK_ENV", "\"" + (System.getenv("CK_ENV") ?: "production") + "\"")
    }
    signingConfigs {
        create("release") {
            val ks = System.getenv("KEYSTORE_FILE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "iteam"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("KEYSTORE_FILE") != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging {
        resources { excludes += setOf("META-INF/versions/9/OSGI-INF/MANIFEST.MF", "META-INF/*.kotlin_module") }
        // The website APK stores its code and native libraries compressed (20 Dec 2026): it had grown to 95 MB, and the
        // website's file limit is 100 MB. How the app works doesn't change. Play builds keep Google's default.
        if (project.hasProperty("smallApk")) { dex { useLegacyPackaging = true }; jniLibs { useLegacyPackaging = true } }
    }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("org.bouncycastle:bcprov-jdk18on:1.79")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("androidx.health.connect:connect-client:1.1.0")   // fitness via Health Connect (Google Fit, Samsung Health…)   // 20 Dec 2026: the phone's own AI (Gemini Nano), where the phone has it
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    // ✨ Scan & fill (20 Dec 2026): text reading through Google Play services (models download once; keeps the APK small).
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.1")
    implementation("com.google.mlkit:face-detection:16.1.7")   // bundled model: works without Play services
    implementation("androidx.camera:camera-core:1.4.1")        // live blink camera for punch selfies
    implementation("androidx.camera:camera-camera2:1.4.1")
    implementation("androidx.camera:camera-lifecycle:1.4.1")
    implementation("androidx.camera:camera-view:1.4.1")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.firebase:firebase-messaging:24.1.0")
    implementation("com.google.android.play:app-update-ktx:2.1.0")
}
