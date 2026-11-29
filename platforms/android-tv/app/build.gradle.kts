plugins {
    id("com.android.application")
}

android {
    namespace = "io.github.iamalisufyan.stremioplus.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.iamalisufyan.stremioplus.tv"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        // Prototype: the test TV is 32-bit ARM; arm64 for newer TVs.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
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
