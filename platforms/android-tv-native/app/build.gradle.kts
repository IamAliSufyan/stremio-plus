plugins {
    id("com.android.application")
}

// A native TV app built for slow, low-memory TVs: plain Android views, Media3 for playback,
// no other libraries. It installs next to the WebView app (platforms/android-tv).
android {
    namespace = "io.github.iamalisufyan.stremioplus.tvnative"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.iamalisufyan.stremioplus.tvnative"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
