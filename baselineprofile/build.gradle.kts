plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "app.aniverse.local.baselineprofile"
    compileSdk = 36

    defaultConfig {
        // BaselineProfileRule and Macrobenchmark both need a debuggable device on API >= 28.
        minSdk = 28
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // This module instruments the app and is never shipped. A com.android.test module registers
    // no signing configs of its own; AGP signs the test APK with the target app's debug key.
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// No androidx.baselineProfile block here: on a com.android.test module the extension only carries
// the collector options (managed devices, connected devices). `saveInSrc` is a property of the
// module that consumes the profile, and `saveInSrc` on this module does not resolve.
// After a run, copy the generated profile to app/src/main/baselineProfiles/baseline-prof.txt.

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
