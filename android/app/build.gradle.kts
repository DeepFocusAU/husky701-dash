plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.husky701.dash"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.husky701.dash"
        minSdk = 28          // Note 10 shipped with Android 9, runs up to Android 12
        targetSdk = 34
        versionCode = 2
        versionName = "0.2"
    }
    buildFeatures { buildConfig = true }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed with the debug key so it installs straight away. Use your own key for keeps.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }     // android.util.Log in tests
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
