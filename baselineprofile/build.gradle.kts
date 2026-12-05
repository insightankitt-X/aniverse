plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "app.aniverse.local.baselineprofile"
    compileSdk = 36

    defaultConfig {
        // BaselineProfileRule and Macrobenchmark both need a debuggable device API >= 28.
        minSdk = 28
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // This module instruments the app; it is not shipped.
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

// Copy the generated file to app/src/main/baselineProfiles/baseline-prof.txt so AGP packages it.
baselineProfile {
    saveInSrc = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
