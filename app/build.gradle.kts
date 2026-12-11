import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Upload key for Google Play. Created once by make-upload-key.ps1 (project root),
// which writes keystore.properties. Both files are git-ignored: back them up safely!
val keyProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val hasUploadKey = keyProps.getProperty("storeFile")?.let { rootProject.file(it).exists() } == true

// Real AdMob ids live in admob.properties (git-ignored), so they never end up in a public repo:
//   appId=ca-app-pub-XXXXXXXXXXXXXXXX~XXXXXXXXXX
//   rewardedId=ca-app-pub-XXXXXXXXXXXXXXXX/XXXXXXXXXX
// Without that file, release builds fall back to Google's public test ids.
val admobProps = Properties().apply {
    val f = rootProject.file("admob.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val testAppId = "ca-app-pub-3940256099942544~3347511713"
val testRewardedId = "ca-app-pub-3940256099942544/5224354917"

android {
    namespace = "com.jellypop.game"
    compileSdk = 36

    signingConfigs {
        if (hasUploadKey) {
            create("upload") {
                storeFile = rootProject.file(keyProps.getProperty("storeFile"))
                storePassword = keyProps.getProperty("storePassword")
                keyAlias = keyProps.getProperty("keyAlias")
                keyPassword = keyProps.getProperty("keyPassword")
            }
        }
    }

    defaultConfig {
        applicationId = "com.jellypop.game"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        // AdMob: debug builds always use Google's TEST ads (never click your own real ads),
        // release builds use the real ids from admob.properties (see above).
        debug {
            manifestPlaceholders["admobAppId"] = testAppId
            resValue("string", "admob_rewarded_id", testRewardedId)
        }
        release {
            manifestPlaceholders["admobAppId"] = admobProps.getProperty("appId", testAppId)
            resValue("string", "admob_rewarded_id", admobProps.getProperty("rewardedId", testRewardedId))
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Signed with the upload key once it exists; until then with the debug key
            // (fine for testing, but Google Play rejects debug-signed bundles).
            signingConfig = if (hasUploadKey) signingConfigs.getByName("upload") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

// The game itself is plain Android Canvas + SoundPool. The only libraries are for
// opt-in rewarded ads (skins) and the consent form Google requires in the EU/UK.
dependencies {
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")
}
