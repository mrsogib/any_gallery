plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.anygallery"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.anygallery"
        // PROTECTED (owner rule). What: works from API (Application Programming Interface level) 23 to the newest.
        // How: do not raise minSdk; guard every newer call with `if (Build.VERSION.SDK_INT >= n)`;
        // the lint report lists unguarded ones. Why: Android 6.0 phones must keep working.
        minSdk = 23          // Android 6.0 (owner rule: Android 6 to 16+)
        targetSdk = 35       // raise to 36 after testing on Android 16 (see README)
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    // What: Android version check. How: lint looks only at API-level problems and writes HTML + XML reports.
    // Why: finds calls that would crash old phones; abortOnError = false so it never stops the APK build.
    lint {
        abortOnError = false
        checkOnly += setOf("NewApi", "InlinedApi", "ObsoleteSdkInt")
        htmlReport = true
        xmlReport = true
        textReport = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Exact (frame-accurate) video cutting
    implementation("androidx.media3:media3-common:1.4.1")
    implementation("androidx.media3:media3-transformer:1.4.1")
}
