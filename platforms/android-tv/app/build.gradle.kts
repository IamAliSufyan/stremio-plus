import java.util.Properties

plugins {
    id("com.android.application")
}

// Release signing: the key lives outside the repo (~/.stremioplus-signing/release.properties,
// or the file STREMIOPLUS_SIGNING points to) and is never committed.
val signing = Properties().apply {
    val f = file(System.getenv("STREMIOPLUS_SIGNING") ?: "${System.getProperty("user.home")}/.stremioplus-signing/release.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "io.github.iamalisufyan.stremioplus.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.iamalisufyan.stremioplus.tv"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.9.0"
        // Many TVs run 32-bit ARM; arm64 for newer ones.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }

    signingConfigs {
        if (signing.isNotEmpty()) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.findByName("release")
        }
    }

    // The page scripts are shared with the other platforms: packed straight from the repo's web/ folder.
    sourceSets["main"].assets.srcDir("../../../web")

    buildFeatures { buildConfig = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("dev.jdtech.mpv:libmpv:0.5.1")
}
