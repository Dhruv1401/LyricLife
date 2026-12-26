plugins {
    id("com.android.application")
}

android {
    namespace = "com.dhruv.lyricmotion"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.dhruv.lyricmotion"
        minSdk = 26
        targetSdk = 34
        versionCode = 12
        versionName = "10.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
}

// No libraries: the app is plain Android framework code (android.jar only).
dependencies {
}
