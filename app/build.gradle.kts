import java.util.Properties

plugins {
    id("com.android.application")
}

val version = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }

android {
    namespace = "com.dhruv.lyricmotion"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dhruv.lyricmotion"
        minSdk = 26
        targetSdk = 36
        versionCode = version.getProperty("VERSION_CODE").toInt()
        versionName = version.getProperty("VERSION_NAME")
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
